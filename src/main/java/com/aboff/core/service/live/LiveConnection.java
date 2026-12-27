package com.aboff.core.service.live;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * The open connection of one page, with everything it listens to.
 * <p>
 * It has a thread of its own, the only one that reads the database for it and sends. Everyone else only
 * leaves word here and goes on at once, so a phone that stopped reading holds up nobody but itself.
 * </p>
 * <p>
 * It never lets its reader notice that something hidden has changed. That includes the time of a
 * {@code beat}: it counts from the last thing that was sent, not from the last time this looked.
 * </p>
 * <p>
 * A feature that fails costs its own topic and nothing else.
 * </p>
 */
@Slf4j
final class LiveConnection {

    /** Limits the memory for a reader who doesn't read. A topic for which more waits is lost. */
    private static final int MOST_WAITING = 16;

    /** When more moments of a topic wait, a new one takes the place of an old one, so they don't end this. */
    private static final int MOST_MOMENTS_WAITING = 8;

    /** Something this connection has to do next. */
    @FunctionalInterface
    private interface Task {
        void run() throws IOException;
    }

    /** What a message is about: a newer one takes the place of one that waits. A moment has no type here. */
    private record Subject(LiveTopic topic, String type, String about) {
    }

    private record Waiting(LiveMessage message, long since) {
    }

    /** What is sent. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Envelope(String topic, String type, Object data) {
    }

    private final Long userId;
    private final SseEmitter emitter;
    private final Function<LiveTopic, Optional<LiveView>> looker;
    private final JsonMapper jsonMapper;
    private final long beatNanos;
    private final long endsAt;

    private final Set<LiveTopic> topics;
    private final LinkedHashSet<LiveTopic> toLookAt;
    private final LinkedHashSet<LiveTopic> overfull = new LinkedHashSet<>();
    private final LinkedHashMap<Subject, Waiting> waiting = new LinkedHashMap<>();
    private final Map<Subject, Integer> lastSteps = new HashMap<>();
    private final Map<LiveTopic, Integer> moments = new HashMap<>();
    private boolean isClosed;

    // Only the connection's own thread uses these.
    private long lastSentAt = System.nanoTime();
    private final Map<LiveTopic, LiveView> told = new HashMap<>();

    /**
     * Prepares a connection. The first thing it does once it runs is to look at every topic, so no
     * change is missed between now and then.
     *
     * @param userId the user who listens
     * @param topics what they listen to
     * @param emitter where to send to
     * @param looker reads anew what the user may know; empty if they aren't signed in any more, and
     *               throws {@link EntityNotFoundException} if they have no access to the topic
     * @param jsonMapper writes what is sent
     * @param beat how long to stay silent at most
     * @param lifetime when to end, so that no connection stays forever; browsers open a new one
     */
    LiveConnection(Long userId, Set<LiveTopic> topics, SseEmitter emitter,
                   Function<LiveTopic, Optional<LiveView>> looker, JsonMapper jsonMapper,
                   Duration beat, Duration lifetime) {
        this.userId = userId;
        this.topics = new LinkedHashSet<>(topics);
        this.toLookAt = new LinkedHashSet<>(topics);
        this.emitter = emitter;
        this.looker = looker;
        this.jsonMapper = jsonMapper;
        this.beatNanos = beat.toNanos();
        this.endsAt = System.nanoTime() + lifetime.toNanos();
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

    /**
     * Leaves word that something has changed. Whether this reader may know is found out later.
     *
     * @param topic where; if the reader doesn't listen to it, nothing happens
     */
    synchronized void look(LiveTopic topic) {
        if (isListeningTo(topic)) {
            toLookAt.add(topic);
            notifyAll();
        }
    }

    /**
     * Leaves a message to be passed on, if the reader may get it when its turn comes.
     *
     * @param topic what it belongs to; if the reader doesn't listen to it, nothing happens
     * @param message the message
     */
    synchronized void pass(LiveTopic topic, LiveMessage message) {
        if (!isListeningTo(topic)) {
            return;
        }
        if (message.isMoment()) {
            int place = moments.merge(topic, 1, Integer::sum) % MOST_MOMENTS_WAITING;
            add(new Subject(topic, null, String.valueOf(place)), message);
            return;
        }
        Subject subject = new Subject(topic, message.type(), message.about());
        if (message.step() >= lastSteps.getOrDefault(subject, message.step())) {
            lastSteps.put(subject, message.step());
            add(subject, message);
        }
    }

    /** Ends the connection. Nothing that still waits is sent. */
    synchronized void close() {
        isClosed = true;
        toLookAt.clear();
        overfull.clear();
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
        } catch (IOException e) {
            isReaderGone = true;
            log.debug("Live connection closed, its reader is gone. user_id: {}", userId);
        } catch (Exception e) {
            log.warn("Live connection failed. user_id: {}", userId, e);
        } finally {
            close();
            // Once sending has failed, the server ends the connection itself.
            if (!isReaderGone) {
                emitter.complete();
            }
        }
    }

    private boolean isListeningTo(LiveTopic topic) {
        return !isClosed && topics.contains(topic);
    }

    private void add(Subject subject, LiveMessage message) {
        waiting.put(subject, new Waiting(message, System.nanoTime()));
        if (waiting.keySet().stream().filter(other -> other.topic().equals(subject.topic())).count() > MOST_WAITING) {
            dropWaiting(subject.topic());
            overfull.add(subject.topic());
        }
        notifyAll();
    }

    private void dropWaiting(LiveTopic topic) {
        waiting.keySet().removeIf(subject -> subject.topic().equals(topic));
    }

    /**
     * Waits for the next task. Null when the connection is to end. Looking goes first, so that nothing
     * is passed on that was hidden while it waited.
     */
    private synchronized Task next() throws InterruptedException {
        while (!isClosed) {
            long now = System.nanoTime();
            long untilEnd = endsAt - now;
            long untilBeat = lastSentAt + beatNanos - now;
            if (untilEnd <= 0) {
                return null;
            }
            if (untilBeat <= 0) {
                return () -> send(write(null, "beat", null));
            }
            if (!overfull.isEmpty()) {
                LiveTopic topic = overfull.removeFirst();
                return () -> lose(topic, new IllegalStateException("More than " + MOST_WAITING + " messages wait"));
            }
            if (!toLookAt.isEmpty()) {
                LiveTopic topic = toLookAt.removeFirst();
                return () -> lookAt(topic);
            }
            if (!waiting.isEmpty()) {
                Map.Entry<Subject, Waiting> first = waiting.pollFirstEntry();
                return () -> passOn(first.getKey().topic(), first.getValue());
            }
            TimeUnit.NANOSECONDS.timedWait(this, Math.min(untilEnd, untilBeat));
        }
        return null;
    }

    private void lookAt(LiveTopic topic) throws IOException {
        String news;
        try {
            Optional<LiveView> view = looker.apply(topic);
            if (view.isEmpty()) {
                close();
                return;
            }
            news = newsFor(topic, view.get());
        } catch (EntityNotFoundException e) {
            end(topic, "gone");
            return;
        } catch (RuntimeException e) {
            lose(topic, e);
            return;
        }
        if (news != null) {
            send(news);
        }
    }

    /** Null if the reader knows it all already. */
    private String newsFor(LiveTopic topic, LiveView view) {
        LiveView earlier = told.put(topic, view);
        boolean isNew = earlier == null || !view.known().equals(earlier.known());
        return isNew ? write(topic, "changed", view.message()) : null;
    }

    private void passOn(LiveTopic topic, Waiting waiting) throws IOException {
        LiveMessage message = waiting.message();
        if (message.isMoment() && System.nanoTime() - waiting.since() >= message.keepFor().toNanos()) {
            return;
        }
        String text;
        try {
            if (!told.get(topic).allows(message.data())) {
                return;
            }
            text = write(topic, message.type(), message.data());
        } catch (RuntimeException e) {
            lose(topic, e);
            return;
        }
        send(text);
    }

    private void lose(LiveTopic topic, RuntimeException reason) throws IOException {
        log.error("Live topic {} failed. user_id: {}", topic, userId, reason);
        end(topic, "lost");
    }

    /** Ends one topic, and the connection with the last one. */
    private void end(LiveTopic topic, String type) throws IOException {
        send(write(topic, type, null));
        synchronized (this) {
            topics.remove(topic);
            toLookAt.remove(topic);
            overfull.remove(topic);
            dropWaiting(topic);
            if (topics.isEmpty()) {
                close();
            }
        }
    }

    /** Before sending, so that data which can't be written doesn't break off a message halfway. */
    private String write(LiveTopic topic, String type, Object data) {
        return jsonMapper.writeValueAsString(new Envelope(topic == null ? null : topic.toString(), type, data));
    }

    private void send(String text) throws IOException {
        if (!isClosed()) {
            emitter.send(SseEmitter.event().data(text, MediaType.APPLICATION_JSON));
            lastSentAt = System.nanoTime();
        }
    }

    private synchronized boolean isClosed() {
        return isClosed;
    }
}
