package com.aboff.core.service.live;

import com.aboff.core.event.CampaignMemberChanged;
import com.aboff.core.event.UserSignedOut;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuthenticationService;
import jakarta.persistence.EntityNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;

/**
 * Keeps the open connections of all pages. A feature tells it when something has changed or is to be
 * passed on; what that means for a certain reader, their connection finds out.
 * <p>
 * They are kept in memory, which is right as long as there is one server.
 * </p>
 */
@Slf4j
@Service
public class LiveConnections implements SmartInitializingSingleton {

    private static final int MOST_PER_USER = 10;
    private static final Duration BEAT = Duration.ofSeconds(25);

    /** There are 10 database connections for everybody. All open connections together use at most this many. */
    private static final int LOOKING_AT_ONCE = 3;

    /** A look that takes longer is worth a warning, because everybody else waits for it. */
    private static final Duration SLOW = Duration.ofSeconds(1);

    private final List<LiveFeature> features;
    private final AuthenticationService authenticationService;
    private final JsonMapper jsonMapper;
    private final Duration lifetime;

    private final Set<LiveConnection> connections = ConcurrentHashMap.newKeySet();
    private final Semaphore looking = new Semaphore(LOOKING_AT_ONCE, true);
    private boolean isStopping;

    /**
     * Constructs the service.
     *
     * @param features everything a page can listen to. Fetched when it is first needed, because the
     *                 features need this service themselves
     * @param authenticationService knows who is still signed in
     * @param jsonMapper writes what is sent
     * @param lifetime how long a connection stays open at most
     */
    public LiveConnections(
            @Lazy List<LiveFeature> features,
            AuthenticationService authenticationService,
            JsonMapper jsonMapper,
            @Value("${application.live.connection-lifetime:30m}") Duration lifetime) {
        this.features = features;
        this.authenticationService = authenticationService;
        this.jsonMapper = jsonMapper;
        this.lifetime = lifetime;
    }

    /**
     * Ends the start of the server if a topic could belong to two features. Called by Spring once all of
     * them are there.
     *
     * @throws IllegalStateException if two features have the same name
     */
    @Override
    public void afterSingletonsInstantiated() {
        Map<String, LiveFeature> byName = new HashMap<>();
        for (LiveFeature feature : features) {
            LiveFeature other = byName.put(feature.name(), feature);
            if (other != null) {
                throw new IllegalStateException("Two live features have the name \"%s\": %s and %s".formatted(
                        feature.name(), other.getClass().getName(), feature.getClass().getName()));
            }
        }
    }

    /**
     * Opens a connection for the current user. Nothing is read here: the connection itself finds out what
     * the user has access to. {@link com.aboff.core.config.WebConfig} makes sure that its request keeps no
     * database connection.
     *
     * @param topics what they want to listen to
     * @param auth the current user
     * @return the connection, empty if they have too many already or the server is stopping
     */
    public Optional<SseEmitter> open(Set<LiveTopic> topics, Authentication auth) {
        Long userId = ((CustomUserDetails) auth.getPrincipal()).getUserId();
        // Without a time limit of its own: the connection knows when to end.
        SseEmitter emitter = new SseEmitter(0L);
        LiveConnection connection = new LiveConnection(userId, topics, emitter,
                topic -> lookAt(topic, userId, auth), jsonMapper, BEAT, lifetime);
        if (!add(connection, userId)) {
            return Optional.empty();
        }
        Thread.ofVirtual().name("live-connection-" + userId).start(() -> {
            try {
                connection.run();
            } finally {
                connections.remove(connection);
            }
        });
        return Optional.of(emitter);
    }

    /**
     * Says that something has changed: what somebody may know, what {@link LiveView#allows} decides by, or
     * who has access. Everyone who listens looks again, and is told only if what they may know is
     * different. Inside a transaction this waits until it is committed.
     *
     * @param topic where something has changed
     */
    public void look(LiveTopic topic) {
        afterCommit(() -> connections.forEach(connection -> connection.look(topic)));
    }

    /**
     * Passes a message on to everyone who listens and {@link LiveView#allows may get it}. Inside a
     * transaction this waits until it is committed.
     *
     * @param topic what it belongs to
     * @param message the message
     */
    public void pass(LiveTopic topic, LiveMessage message) {
        afterCommit(() -> connections.forEach(connection -> connection.pass(topic, message)));
    }

    /**
     * Closes the connections of somebody whose place in a campaign has changed, whatever they listen to.
     * Their browser opens a new one and learns what they have access to now. This comes before anything a
     * feature does after the same change.
     *
     * @param event the user
     */
    @TransactionalEventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    void onMemberChanged(CampaignMemberChanged event) {
        closeAllOf(event.userId());
    }

    /**
     * Closes all connections of somebody who signed out or was signed out. On devices where they are
     * still signed in, the browser opens a new one.
     *
     * @param event the user
     */
    @TransactionalEventListener
    void onSignedOut(UserSignedOut event) {
        closeAllOf(event.userId());
    }

    /** Closes everything when the server stops. Otherwise it would wait for connections that never end. */
    @EventListener(ContextClosedEvent.class)
    synchronized void stop() {
        isStopping = true;
        connections.forEach(this::close);
    }

    /**
     * Reads what the listener may know now. Whether they are still signed in is asked as well, because
     * they can be signed out just before their new connection is known here.
     */
    private Optional<LiveView> lookAt(LiveTopic topic, Long userId, Authentication auth) {
        looking.acquireUninterruptibly();
        try {
            return authenticationService.isSignedIn(userId)
                    ? Optional.of(lookAt(topic, auth))
                    : Optional.empty();
        } finally {
            looking.release();
        }
    }

    private LiveView lookAt(LiveTopic topic, Authentication auth) {
        long start = System.nanoTime();
        try {
            return featureOf(topic).look(topic.id(), auth);
        } finally {
            Duration taken = Duration.ofNanos(System.nanoTime() - start);
            if (taken.compareTo(SLOW) > 0) {
                log.warn("Looking at live topic {} took {} ms. Everybody else waits for it.", topic, taken.toMillis());
            }
        }
    }

    private LiveFeature featureOf(LiveTopic topic) {
        return features.stream()
                .filter(feature -> feature.name().equals(topic.feature()))
                .findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Not found"));
    }

    private synchronized boolean add(LiveConnection connection, Long userId) {
        if (isStopping || connections.stream().filter(other -> other.isOfUser(userId)).count() >= MOST_PER_USER) {
            return false;
        }
        return connections.add(connection);
    }

    private void closeAllOf(Long userId) {
        connections.stream().filter(connection -> connection.isOfUser(userId)).forEach(this::close);
    }

    private void close(LiveConnection connection) {
        connections.remove(connection);
        connection.close();
    }

    /**
     * Until then others still read the old state. {@code afterCompletion} rather than {@code afterCommit},
     * because it is also called if this is used in another callback after the commit.
     */
    private static void afterCommit(Runnable work) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            work.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    work.run();
                }
            }
        });
    }
}
