package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests one connection by itself: what it sends, when, and that nobody waits for it.
 */
@Timeout(10)
class JournalStreamTest {

    private static final Duration LONG = Duration.ofMinutes(5);

    /** The end of a connection, among what was sent. */
    private static final String END = "end";

    private final Recorder recorder = new Recorder();
    private volatile String revision = "r1";
    private volatile String liveLineId = "a";
    private volatile Set<String> mapIds = Set.of("map");
    private JournalStream stream;

    /** Writes down what is sent. Holds it up while a reader doesn't read. */
    private static class Recorder extends SseEmitter {

        private final BlockingQueue<String> sent = new LinkedBlockingQueue<>();
        private volatile CountDownLatch isReading = new CountDownLatch(0);
        private volatile boolean isGone;

        @Override
        public void send(SseEventBuilder event) throws IOException {
            try {
                isReading.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            if (isGone) {
                throw new IOException("Broken pipe");
            }
            StringBuilder text = new StringBuilder();
            event.build().forEach(piece -> text.append(piece.getData()));
            sent.add(text.toString());
        }

        @Override
        public void complete() {
            sent.add(END);
        }

        String next() throws InterruptedException {
            return sent.poll(5, TimeUnit.SECONDS);
        }
    }

    @AfterEach
    void close() {
        recorder.isReading.countDown();
        stream.close();
    }

    @Test
    void beginsWithTheRevisionAndSaysWhenToComeBack() throws Exception {
        start(true, LONG, LONG);

        assertThat(recorder.next()).matches("retry:[1-4]\\d{3}\\s*");
        assertThat(recorder.next()).contains("event:changed", "JournalChangedMessage[revision=r1]");
    }

    @Test
    void saysNothingWhenTheReaderSeesTheSame() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);

        stream.look();
        pass("a", "words", true, 1);

        assertThat(recorder.next()).contains("event:line");
    }

    /** Otherwise a late beat would tell that something hidden has changed. */
    @Test
    void lookingInVainDoesNotPutOffTheBeat() throws Exception {
        startAndSkipTheBeginning(true, Duration.ofMillis(600), LONG);
        long start = System.nanoTime();
        for (int i = 0; i < 4; i++) {
            Thread.sleep(120);
            stream.look();
        }

        assertThat(recorder.next()).contains("event:beat", "{}");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(900));
    }

    @Test
    void endsWhenItsTimeIsUp() throws Exception {
        startAndSkipTheBeginning(true, LONG, Duration.ofMillis(300));

        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void nobodyWaitsForAReaderWhoDoesNotRead() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);

        long start = System.nanoTime();
        for (int step = 2; step <= 1_000; step++) {
            pass("a", "text " + step, true, step);
            stream.look();
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));

        recorder.isReading.countDown();
        assertThat(recorder.next()).contains("stuck");
        assertThat(recorder.next()).contains("text 1000");
    }

    @Test
    void closingDoesNotWaitEitherAndNothingMoreIsSent() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);
        pass("a", "waits", true, 2);

        stream.close();
        pass("a", "too late", true, 3);
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        assertThat(recorder.next()).isEqualTo(END);
    }

    /** While the reader didn't read, the line was hidden, and with it a text that they haven't got yet. */
    @Test
    void doesNotSendATextThatWasHiddenWhileItWaited() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);
        pass("a", "a slip", true, 2);

        liveLineId = null;
        revision = "r2";
        stream.look();
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        assertThat(recorder.next()).contains("event:changed", "r2");
        pass("a", "written later", true, 3);
        assertThat(recorder.next()).contains("written later");
    }

    @Test
    void tellsWhenAnotherLineIsLive() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);

        liveLineId = "b";
        stream.look();

        assertThat(recorder.next()).contains("event:changed");
    }

    @Test
    void endsWhenTooMuchWaits() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("stuck", "words", true, 1);
        Thread.sleep(100);

        for (int i = 0; i < 17; i++) {
            pass("line" + i, "words", true, 1);
        }
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void looksOnceForManyChangesThatWait() throws Exception {
        AtomicInteger looks = new AtomicInteger();
        CountDownLatch firstLook = new CountDownLatch(1);
        start(() -> {
            looks.incrementAndGet();
            awaitQuietly(firstLook);
            return state(true);
        }, LONG, LONG);
        Thread.sleep(100);

        for (int i = 0; i < 50; i++) {
            stream.look();
        }
        pass("a", "words", true, 1);
        firstLook.countDown();
        recorder.next();
        recorder.next();
        recorder.next();

        assertThat(looks).hasValue(2);
    }

    @Test
    void dropsATextThatWasOvertaken() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);

        pass("a", "third", false, 3);
        assertThat(recorder.next()).contains("third", "live=false");
        pass("b", "first of another", true, 1);
        assertThat(recorder.next()).contains("first of another");
        pass("a", "second", true, 2);
        pass("b", "without a new number", true, 1);

        assertThat(recorder.next()).contains("without a new number");
    }

    @Test
    void gameMastersDoNotGetTheLine() throws Exception {
        startAndSkipTheBeginning(false, LONG, LONG);

        pass("a", "words", true, 1);
        revision = "r2";
        stream.look();

        assertThat(recorder.next()).contains("event:changed", "r2");
    }

    @Test
    void passesOnPingsToWhoeverSeesTheMap() throws Exception {
        for (boolean isPlayer : List.of(true, false)) {
            startAndSkipTheBeginning(isPlayer, LONG, LONG);

            ping("another map", "Pell");
            ping("map", "Maren");
            ping("map", "Maren");

            for (int i = 0; i < 2; i++) {
                assertThat(recorder.next())
                        .contains("event:ping", "JournalPingMessage[pageId=map, x=0.25, y=0.75, name=Maren]");
            }
            stream.close();
            assertThat(recorder.next()).isEqualTo(END);
        }
    }

    /** Hiding the map says so with a look, which goes before everything that waits. */
    @Test
    void doesNotSendAPingWhoseMapWasHiddenWhileItWaited() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);
        ping("map", "Maren");

        mapIds = Set.of();
        revision = "r2";
        stream.look();
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        assertThat(recorder.next()).contains("event:changed", "r2");
        pass("a", "later", true, 2);
        assertThat(recorder.next()).contains("later");
    }

    @Test
    void pingsThatWaitDoNotEndTheConnection() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);

        for (int i = 1; i <= 100; i++) {
            ping("map", "ping " + i);
        }
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        for (int i = 0; i < 8; i++) {
            assertThat(recorder.next()).containsPattern("name=ping (9[3-9]|100)]");
        }
        pass("a", "later", true, 2);
        assertThat(recorder.next()).contains("later");
    }

    @Test
    void dropsAPingThatWaitedTooLong() throws Exception {
        startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isReading = new CountDownLatch(1);
        pass("a", "stuck", true, 1);
        Thread.sleep(100);
        ping("map", "Maren");
        Thread.sleep(3_000);
        recorder.isReading.countDown();

        assertThat(recorder.next()).contains("stuck");
        ping("map", "Pell");
        assertThat(recorder.next()).contains("Pell");
    }

    @Test
    void endsWhenTheReaderHasNoAccessAnyMore() throws Exception {
        start(() -> {
            throw new EntityNotFoundException("Not found");
        }, LONG, LONG);
        recorder.next();

        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void endsWhenTheJournalCannotBeRead() throws Exception {
        start(() -> {
            throw new IllegalStateException("No database");
        }, LONG, LONG);
        recorder.next();

        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void leavesABrokenConnectionToTheServer() throws Exception {
        Thread thread = startAndSkipTheBeginning(true, LONG, LONG);
        recorder.isGone = true;
        pass("a", "words", true, 1);

        thread.join();
        assertThat(recorder.sent).isEmpty();
    }

    private Thread startAndSkipTheBeginning(boolean isPlayer, Duration beat, Duration lifetime) throws Exception {
        Thread thread = start(isPlayer, beat, lifetime);
        assertThat(List.of(recorder.next(), recorder.next())).last().asString().contains("event:changed");
        return thread;
    }

    private Thread start(boolean isPlayer, Duration beat, Duration lifetime) {
        return start(() -> state(isPlayer), beat, lifetime);
    }

    private Thread start(Supplier<JournalStreamState> stateReader, Duration beat, Duration lifetime) {
        stream = new JournalStream(1L, 7L, recorder, stateReader, beat, lifetime);
        return Thread.startVirtualThread(stream::run);
    }

    private JournalStreamState state(boolean isPlayer) {
        return new JournalStreamState(isPlayer, revision, revision, liveLineId, mapIds);
    }

    private void ping(String mapId, String name) {
        stream.pass(new JournalPingMessage(mapId, 0.25, 0.75, name));
    }

    private void pass(String lineId, String text, boolean isLive, int step) {
        stream.pass(new JournalLineTyped(1L, "page", lineId, text, isLive, step));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
