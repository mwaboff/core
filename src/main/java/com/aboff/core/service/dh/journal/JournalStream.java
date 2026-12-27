package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.model.dto.dh.response.journal.JournalChangedMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalLineMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * One open connection to a campaign's journal.
 * <p>
 * It has a thread of its own, the only one that reads the database for it and sends. Everyone else only
 * leaves word here and goes on at once, so a phone that stopped reading holds up nobody but itself.
 * </p>
 * <p>
 * It never lets its reader notice that something hidden has changed. That includes the time of a
 * {@code beat}: it counts from the last thing that was sent, not from the last time this looked.
 * </p>
 */
@Slf4j
final class JournalStream {

    /** Limits the memory for a reader who doesn't read. Newer things replace older ones, so little waits. */
    private static final int MOST_WAITING = 16;

    private static final String LOOK = "look";
    private static final String LINE = "line ";
    private static final String PING = "ping ";

    /** When more pings wait, a new one takes the place of an old one, so that they don't end the connection. */
    private static final int MOST_PINGS_WAITING = 8;

    /** Later nobody would know what was meant. */
    private static final long PING_NANOS = Duration.ofSeconds(3).toNanos();

    /** Something this connection still has to do. */
    @FunctionalInterface
    private interface Task {
        void run() throws IOException;
    }

    private final Long campaignId;
    private final Long userId;
    private final SseEmitter emitter;
    private final Supplier<JournalStreamState> stateReader;
    private final long beatNanos;
    private final long endsAt;

    /** By what they are about: a newer one takes the place of one that waits. A look is always the first. */
    private final LinkedHashMap<String, Task> waiting = new LinkedHashMap<>();
    private final Map<String, Integer> lastSteps = new HashMap<>();
    private int pings;
    private boolean isClosed;

    // Only the connection's own thread uses these.
    private long lastSentAt = System.nanoTime();
    private JournalStreamState told;

    /**
     * Prepares a connection. The first thing it does once it runs is to look at the journal, so no
     * change is missed between now and then.
     *
     * @param campaignId the ID of the campaign
     * @param userId the user who listens
     * @param emitter where to send to
     * @param stateReader reads the state of the user's journal anew; throws
     *                    {@link EntityNotFoundException} if they have no access any more
     * @param beat how long to stay silent at most
     * @param lifetime when to end, so that no connection stays forever; browsers open a new one
     */
    JournalStream(Long campaignId, Long userId, SseEmitter emitter, Supplier<JournalStreamState> stateReader,
                  Duration beat, Duration lifetime) {
        this.campaignId = campaignId;
        this.userId = userId;
        this.emitter = emitter;
        this.stateReader = stateReader;
        this.beatNanos = beat.toNanos();
        this.endsAt = System.nanoTime() + lifetime.toNanos();
        look();
    }

    /**
     * Checks whether the connection leads to this campaign.
     *
     * @param id the ID of a campaign
     * @return true if it does
     */
    boolean isOfCampaign(Long id) {
        return campaignId.equals(id);
    }

    /**
     * Checks whether this user listens.
     *
     * @param id the ID of a user
     * @return true if they do
     */
    boolean isOfUser(Long id) {
        return userId.equals(id);
    }

    /** Leaves word that the journal has changed. Whether this reader may know is found out later. */
    synchronized void look() {
        if (!isClosed) {
            waiting.putFirst(LOOK, this::lookNow);
            notifyAll();
        }
    }

    /**
     * Leaves the text of the live line to be passed on. A text that was overtaken by a later one is
     * dropped.
     *
     * @param line the line
     */
    synchronized void pass(JournalLineTyped line) {
        if (line.step() >= lastSteps.getOrDefault(line.lineId(), line.step())) {
            lastSteps.put(line.lineId(), line.step());
            add(LINE + line.lineId(), () -> sendLine(line));
        }
    }

    /**
     * Leaves a ping to be passed on, if the reader still sees the map when its turn comes.
     *
     * @param ping the ping
     */
    synchronized void pass(JournalPingMessage ping) {
        long arrivedAt = System.nanoTime();
        pings = (pings + 1) % MOST_PINGS_WAITING;
        add(PING + pings, () -> sendPing(ping, arrivedAt));
    }

    /** Ends the connection. Nothing that still waits is sent. */
    synchronized void close() {
        isClosed = true;
        waiting.clear();
        notifyAll();
    }

    /** Sends until the connection ends, for whatever reason. For the connection's own thread. */
    void run() {
        boolean isReaderGone = false;
        try {
            // At random, so that not everybody comes back at once after a restart.
            emitter.send(SseEmitter.event().reconnectTime(ThreadLocalRandom.current().nextLong(1_000, 5_000)));
            for (Task task = next(); task != null; task = next()) {
                task.run();
            }
        } catch (EntityNotFoundException e) {
            log.debug("Journal stream closed, no access any more. campaign_id: {}, user_id: {}", campaignId, userId);
        } catch (IOException e) {
            isReaderGone = true;
            log.debug("Journal stream closed, its reader is gone. campaign_id: {}, user_id: {}", campaignId, userId);
        } catch (Exception e) {
            log.warn("Journal stream failed. campaign_id: {}, user_id: {}", campaignId, userId, e);
        } finally {
            close();
            // Once sending has failed, the server ends the connection itself.
            if (!isReaderGone) {
                emitter.complete();
            }
        }
    }

    private synchronized void add(String about, Task task) {
        if (isClosed) {
            return;
        }
        waiting.put(about, task);
        if (waiting.size() > MOST_WAITING) {
            close();
        }
        notifyAll();
    }

    /** Waits for the next task. Null when the connection is to end. */
    private synchronized Task next() throws InterruptedException {
        while (!isClosed) {
            long now = System.nanoTime();
            long untilEnd = endsAt - now;
            long untilBeat = lastSentAt + beatNanos - now;
            if (untilEnd <= 0) {
                return null;
            }
            if (untilBeat <= 0) {
                return () -> send("beat", Map.of());
            }
            if (!waiting.isEmpty()) {
                return waiting.pollFirstEntry().getValue();
            }
            TimeUnit.NANOSECONDS.timedWait(this, Math.min(untilEnd, untilBeat));
        }
        return null;
    }

    private void lookNow() throws IOException {
        JournalStreamState state = stateReader.get();
        keepOnlyLine(state.liveLineId());
        boolean isNew = state.isNewSince(told);
        told = state;
        if (isNew) {
            send("changed", new JournalChangedMessage(state.revision()));
        }
    }

    /** Drops waiting texts of any other line: since they were typed, it may have been hidden. */
    private synchronized void keepOnlyLine(String liveLineId) {
        waiting.keySet().removeIf(about -> about.startsWith(LINE) && !about.equals(LINE + liveLineId));
    }

    /** Game masters don't get it: one of them is typing it. */
    private void sendLine(JournalLineTyped line) throws IOException {
        if (told.isPlayer()) {
            send("line", new JournalLineMessage(line.pageId(), line.lineId(), line.text(), line.isLive()));
        }
    }

    /** Whatever hides a map leaves word to look, and that goes first. So what was told last is still true. */
    private void sendPing(JournalPingMessage ping, long arrivedAt) throws IOException {
        if (told.mapIds().contains(ping.pageId()) && System.nanoTime() - arrivedAt < PING_NANOS) {
            send("ping", ping);
        }
    }

    private void send(String name, Object data) throws IOException {
        if (!isClosed()) {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            lastSentAt = System.nanoTime();
        }
    }

    private synchronized boolean isClosed() {
        return isClosed;
    }
}
