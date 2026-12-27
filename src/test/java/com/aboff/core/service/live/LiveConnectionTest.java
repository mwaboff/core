package com.aboff.core.service.live;

import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests one connection by itself, with made-up features: what it sends, when, and that nobody waits for
 * it.
 */
@Timeout(10)
@ExtendWith(OutputCaptureExtension.class)
class LiveConnectionTest {

    private static final Duration LONG = Duration.ofMinutes(5);
    private static final LiveTopic WEATHER = new LiveTopic("weather", 1L);
    private static final LiveTopic TIDES = new LiveTopic("tides", 2L);

    /** The end of a connection, among what was sent. */
    private static final String END = "end";

    /** What a reader may know: a word, and the places whose messages they may get. */
    private record View(String known, Set<String> places) implements LiveView {

        @Override
        public Object message() {
            return Map.of("now", known);
        }

        @Override
        public boolean allows(Object data) {
            return data instanceof Report report && places.contains(report.place());
        }
    }

    private record Report(String place, String text) {
    }

    /** Can't be written as JSON. */
    private static class Unwritable {
        public String getText() {
            throw new IllegalStateException("Not loaded");
        }
    }

    private final Recorder recorder = new Recorder();
    private final Map<LiveTopic, Supplier<LiveView>> views = new ConcurrentHashMap<>();
    private LiveConnection connection;

    /** Writes down what is sent. Holds it up while a reader doesn't read. */
    private static class Recorder extends SseEmitter {

        private final BlockingQueue<String> sent = new LinkedBlockingQueue<>();
        private volatile CountDownLatch isReading = new CountDownLatch(0);
        private volatile boolean isGone;

        @Override
        public void send(SseEventBuilder event) throws IOException {
            awaitQuietly(isReading);
            if (isGone) {
                throw new IOException("Broken pipe");
            }
            StringBuilder text = new StringBuilder();
            event.build().forEach(piece -> text.append(piece.getData()));
            sent.add(text.toString().strip());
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
        connection.close();
    }

    // ==================== CHANGES ====================

    @Test
    void beginsWithEveryTopicAndSaysWhenToComeBack() throws Exception {
        knows(WEATHER, "rain");
        knows(TIDES, "low");
        start(LONG, LONG, WEATHER, TIDES);

        assertThat(recorder.next()).matches("retry:[1-4]\\d{3}");
        assertThat(recorder.next())
                .isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"changed\",\"data\":{\"now\":\"rain\"}}");
        assertThat(recorder.next())
                .isEqualTo("data:{\"topic\":\"tides:2\",\"type\":\"changed\",\"data\":{\"now\":\"low\"}}");
    }

    @Test
    void aFeatureNeedNotSayWhatHasChanged() throws Exception {
        views.put(WEATHER, () -> () -> "rain");
        start(LONG, LONG, WEATHER);
        recorder.next();

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"changed\",\"data\":{}}");
    }

    @Test
    void nobodyGetsAMessageUntilTheFeatureAllowsIt() throws Exception {
        views.put(WEATHER, () -> () -> "rain");
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);

        connection.pass(WEATHER, report("here", "not allowed by itself", 1));
        connection.pass(TIDES, report("here", "of the tides", 1));

        assertThat(recorder.next()).contains("of the tides");
    }

    @Test
    void saysNothingWhenTheReaderKnowsItAlready() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        connection.look(WEATHER);
        connection.pass(WEATHER, report("here", "words", 1));

        assertThat(recorder.next()).contains("\"type\":\"report\"");
    }

    @Test
    void eachTopicIsLookedAtByItself() throws Exception {
        AtomicInteger looksAtWeather = new AtomicInteger();
        views.put(WEATHER, () -> view("rain " + looksAtWeather.incrementAndGet()));
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);

        knows(TIDES, "high");
        connection.look(TIDES);

        assertThat(recorder.next()).contains("tides:2", "high");
        assertThat(looksAtWeather).hasValue(1);
    }

    @Test
    void hearsNothingOfOtherTopics() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        connection.look(TIDES);
        connection.pass(TIDES, report("here", "of the tides", 1));
        connection.pass(new LiveTopic("weather", 2L), report("here", "somewhere else", 1));
        connection.pass(WEATHER, report("here", "words", 1));

        assertThat(recorder.next()).contains("words");
    }

    @Test
    void looksOnceForManyChangesThatWait() throws Exception {
        AtomicInteger looks = new AtomicInteger();
        CountDownLatch firstLook = new CountDownLatch(1);
        views.put(WEATHER, () -> {
            looks.incrementAndGet();
            awaitQuietly(firstLook);
            return view("rain");
        });
        start(LONG, LONG, WEATHER);
        Thread.sleep(100);

        for (int i = 0; i < 50; i++) {
            connection.look(WEATHER);
        }
        connection.pass(WEATHER, report("here", "words", 1));
        firstLook.countDown();
        recorder.next();
        recorder.next();
        recorder.next();

        assertThat(looks).hasValue(2);
    }

    // ==================== TIME ====================

    /** Otherwise a late beat would tell that something hidden has changed. */
    @Test
    void lookingInVainDoesNotPutOffTheBeat() throws Exception {
        startAndSkipTheBeginning(Duration.ofMillis(600), LONG);
        long start = System.nanoTime();
        for (int i = 0; i < 4; i++) {
            Thread.sleep(120);
            connection.look(WEATHER);
        }

        assertThat(recorder.next()).isEqualTo("data:{\"type\":\"beat\"}");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(900));
    }

    /** The same for a message that this reader doesn't get. */
    @Test
    void aMessageThatIsNotAllowedDoesNotPutOffTheBeat() throws Exception {
        startAndSkipTheBeginning(Duration.ofMillis(600), LONG);
        long start = System.nanoTime();
        for (int i = 1; i <= 4; i++) {
            Thread.sleep(120);
            connection.pass(WEATHER, report("hidden", "words", i));
        }

        assertThat(recorder.next()).isEqualTo("data:{\"type\":\"beat\"}");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(900));
    }

    @Test
    void endsWhenItsTimeIsUp() throws Exception {
        startAndSkipTheBeginning(LONG, Duration.ofMillis(300));

        assertThat(recorder.next()).isEqualTo(END);
    }

    // ==================== A READER WHO DOESN'T READ ====================

    @Test
    void nobodyWaitsForAReaderWhoDoesNotRead() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();

        long start = System.nanoTime();
        for (int step = 2; step <= 1_000; step++) {
            connection.pass(WEATHER, report("here", "text " + step, step));
            connection.look(WEATHER);
        }
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(1));

        readAgain();
        assertThat(recorder.next()).contains("text 1000");
    }

    @Test
    void closingDoesNotWaitEitherAndNothingMoreIsSent() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();
        connection.pass(WEATHER, report("here", "waits", 2));

        connection.close();
        connection.pass(WEATHER, report("here", "too late", 3));
        connection.look(WEATHER);

        readAgain();
        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void losesATopicForWhichTooMuchWaits() throws Exception {
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);
        stopReading();
        connection.pass(TIDES, report("here", "of the tides", 1));

        for (int i = 0; i < 40; i++) {
            connection.pass(WEATHER, LiveMessage.latest("report", "report " + i, 1, new Report("here", "words")));
        }

        readAgain();
        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"lost\"}");
        assertThat(recorder.next()).contains("of the tides");
        assertTidesGoOn();
    }

    @Test
    void endsWhenTooMuchWaitsForItsOnlyTopic() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();

        for (int i = 0; i < 17; i++) {
            connection.pass(WEATHER, LiveMessage.latest("report", "report " + i, 1, new Report("here", "words")));
        }

        readAgain();
        assertThat(recorder.next()).contains("lost");
        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void whatWaitsIsCountedForEachTopic() throws Exception {
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);
        stopReading();

        for (int i = 0; i < 10; i++) {
            for (LiveTopic topic : List.of(WEATHER, TIDES)) {
                connection.pass(topic, LiveMessage.latest("report", "report " + i, 1, new Report("here", "words")));
            }
        }

        readAgain();
        for (int i = 0; i < 20; i++) {
            assertThat(recorder.next()).contains("words");
        }
    }

    // ==================== MESSAGES ====================

    /** Hiding says so with a look, which goes before everything that waits. */
    @Test
    void doesNotSendWhatWasHiddenWhileItWaited() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();
        connection.pass(WEATHER, report("here", "a slip", 2));
        connection.pass(WEATHER, moment("here", "a slip as well", LONG));

        views.put(WEATHER, () -> new View("sun", Set.of("there")));
        connection.look(WEATHER);

        readAgain();
        assertThat(recorder.next()).contains("\"type\":\"changed\"", "sun");
        connection.pass(WEATHER, report("there", "written later", 3));
        assertThat(recorder.next()).contains("written later");
    }

    @Test
    void doesNotSendWhatWaitedForATopicThatIsGone() throws Exception {
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);
        stopReading();
        connection.pass(WEATHER, report("here", "not for them any more", 2));
        connection.pass(TIDES, report("here", "of the tides", 1));

        views.put(WEATHER, () -> {
            throw new EntityNotFoundException("Not found");
        });
        connection.look(WEATHER);

        readAgain();
        assertThat(recorder.next()).contains("weather:1", "gone");
        assertThat(recorder.next()).contains("of the tides");
    }

    @Test
    void sendsOnlyWhatTheReaderMayGet() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        connection.pass(WEATHER, report("hidden", "words", 1));
        connection.pass(WEATHER, moment("hidden", "words", LONG));
        connection.pass(WEATHER, moment("here", "good news", LONG));

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"moment\","
                + "\"data\":{\"place\":\"here\",\"text\":\"good news\"}}");
    }

    @Test
    void dropsATextThatWasOvertaken() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        connection.pass(WEATHER, LiveMessage.latest("report", "a", 3, new Report("here", "third")));
        assertThat(recorder.next()).contains("third");
        connection.pass(WEATHER, LiveMessage.latest("report", "b", 1, new Report("here", "first of another")));
        assertThat(recorder.next()).contains("first of another");
        connection.pass(WEATHER, LiveMessage.latest("report", "a", 2, new Report("here", "second")));
        connection.pass(WEATHER, LiveMessage.latest("report", "b", 1, new Report("here", "without a new number")));

        assertThat(recorder.next()).contains("without a new number");
    }

    @Test
    void everyMomentIsSentEvenIfItSaysTheSame() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        connection.pass(WEATHER, moment("here", "thunder", LONG));
        connection.pass(WEATHER, moment("here", "thunder", LONG));

        assertThat(recorder.next()).contains("thunder");
        assertThat(recorder.next()).contains("thunder");
    }

    @Test
    void momentsThatWaitDoNotEndTheConnection() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();

        for (int i = 1; i <= 100; i++) {
            connection.pass(WEATHER, moment("here", "thunder " + i, LONG));
        }

        readAgain();
        for (int i = 0; i < 8; i++) {
            assertThat(recorder.next()).containsPattern("thunder (9[3-9]|100)\"");
        }
        connection.pass(WEATHER, report("here", "later", 2));
        assertThat(recorder.next()).contains("later");
    }

    @Test
    void dropsAMomentThatWaitedTooLong() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);
        stopReading();
        connection.pass(WEATHER, moment("here", "over", Duration.ofMillis(200)));
        connection.pass(WEATHER, moment("here", "still worth it", LONG));
        Thread.sleep(250);

        readAgain();
        assertThat(recorder.next()).contains("still worth it");
    }

    // ==================== THE END OF A TOPIC ====================

    @Test
    void aTopicWithoutAccessIsGoneAndTheOthersGoOn(CapturedOutput log) throws Exception {
        views.put(WEATHER, () -> {
            throw new EntityNotFoundException("Not found");
        });
        knows(TIDES, "low");
        start(LONG, LONG, WEATHER, TIDES);
        recorder.next();

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"gone\"}");
        assertThat(recorder.next()).contains("tides:2", "low");
        knows(WEATHER, "rain");
        connection.look(WEATHER);
        connection.pass(WEATHER, report("here", "words", 1));
        connection.pass(TIDES, report("here", "of the tides", 1));
        assertThat(recorder.next()).contains("of the tides");
        assertThat(log.getOut()).doesNotContain(" ERROR ");
    }

    @Test
    void aTopicThatFailsIsLostAndTheOthersGoOn(CapturedOutput log) throws Exception {
        knows(TIDES, "low");
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);

        views.put(WEATHER, () -> {
            throw new IllegalStateException("A mistake in the weather");
        });
        connection.look(WEATHER);

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"lost\"}");
        assertTidesGoOn();
        assertThat(log.getOut()).containsPattern(" ERROR .*weather:1").contains("A mistake in the weather");
    }

    @Test
    void aFeatureThatCannotDecideIsLost() throws Exception {
        knows(TIDES, "low");
        views.put(WEATHER, () -> new LiveView() {
            @Override
            public Object known() {
                return "rain";
            }

            @Override
            public boolean allows(Object data) {
                throw new IllegalStateException("A mistake in the weather");
            }
        });
        startAndSkipTheBeginning(LONG, LONG, WEATHER, TIDES);

        connection.pass(WEATHER, report("here", "words", 1));

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"lost\"}");
        assertTidesGoOn();
    }

    /** Such as something of the database that wasn't loaded. Nothing of it is sent, not even a beginning. */
    @Test
    void aFeatureWhoseDataCannotBeWrittenIsLost() throws Exception {
        knows(TIDES, "low");
        views.put(WEATHER, () -> new LiveView() {
            @Override
            public Object known() {
                return "rain";
            }

            @Override
            public Object message() {
                return new Unwritable();
            }
        });
        start(LONG, LONG, WEATHER, TIDES);
        recorder.next();

        assertThat(recorder.next()).isEqualTo("data:{\"topic\":\"weather:1\",\"type\":\"lost\"}");
        assertThat(recorder.next()).contains("tides:2", "low");
        assertTidesGoOn();
    }

    @Test
    void endsWithItsLastTopic() throws Exception {
        views.put(WEATHER, () -> {
            throw new EntityNotFoundException("Not found");
        });
        views.put(TIDES, () -> {
            throw new IllegalStateException("No database");
        });
        start(LONG, LONG, WEATHER, TIDES);
        recorder.next();

        assertThat(recorder.next()).contains("gone");
        assertThat(recorder.next()).contains("lost");
        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void endsWithoutAWordForSomebodyWhoIsNotSignedInAnyMore() throws Exception {
        startAndSkipTheBeginning(LONG, LONG);

        views.remove(WEATHER);
        connection.look(WEATHER);

        assertThat(recorder.next()).isEqualTo(END);
    }

    @Test
    void leavesABrokenConnectionToTheServer() throws Exception {
        Thread thread = startAndSkipTheBeginning(LONG, LONG);
        recorder.isGone = true;
        connection.pass(WEATHER, report("here", "words", 1));

        thread.join();
        assertThat(recorder.sent).isEmpty();
    }

    // ==================== HELPERS ====================

    private void knows(LiveTopic topic, String known) {
        views.put(topic, () -> view(known));
    }

    private static LiveView view(String known) {
        return new View(known, Set.of("here"));
    }

    private static LiveMessage report(String place, String text, int step) {
        return LiveMessage.latest("report", "today", step, new Report(place, text));
    }

    private static LiveMessage moment(String place, String text, Duration keepFor) {
        return LiveMessage.moment("moment", new Report(place, text), keepFor);
    }

    private void assertTidesGoOn() throws Exception {
        knows(TIDES, "high");
        connection.look(TIDES);
        assertThat(recorder.next()).contains("tides:2", "high");
    }

    /** The reader stops while something is being sent. */
    private void stopReading() throws Exception {
        recorder.isReading = new CountDownLatch(1);
        connection.pass(WEATHER, report("here", "stuck", 1));
        Thread.sleep(100);
    }

    private void readAgain() throws Exception {
        recorder.isReading.countDown();
        assertThat(recorder.next()).contains("stuck");
    }

    /** Listens to the weather. */
    private Thread startAndSkipTheBeginning(Duration beat, Duration lifetime) throws Exception {
        knows(WEATHER, "rain");
        return startAndSkipTheBeginning(beat, lifetime, WEATHER);
    }

    private Thread startAndSkipTheBeginning(Duration beat, Duration lifetime, LiveTopic... topics) throws Exception {
        views.computeIfAbsent(WEATHER, _ -> () -> view("rain"));
        Thread thread = start(beat, lifetime, topics);
        recorder.next();
        for (LiveTopic topic : topics) {
            assertThat(recorder.next()).contains(topic.toString(), "\"type\":\"changed\"");
        }
        return thread;
    }

    private Thread start(Duration beat, Duration lifetime, LiveTopic... topics) {
        connection = new LiveConnection(7L, new LinkedHashSet<>(List.of(topics)), recorder,
                topic -> Optional.ofNullable(views.get(topic)).map(Supplier::get), new JsonMapper(), beat, lifetime);
        return Thread.startVirtualThread(connection::run);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
