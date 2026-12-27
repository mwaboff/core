package com.aboff.core.service.dh.journal;

import com.aboff.core.event.CampaignMemberChanged;
import com.aboff.core.event.JournalChanged;
import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.event.UserSignedOut;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuthenticationService;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Keeps the open connections to the journals and tells them when to look again. What has changed is
 * never said here: each connection finds out for its own reader.
 * <p>
 * They are kept in memory, which is right as long as there is one server.
 * </p>
 */
@Service
public class JournalStreams {

    private static final int MOST_PER_USER = 10;
    private static final Duration BEAT = Duration.ofSeconds(25);

    /** There are 10 database connections for everybody. All open streams together use at most this many. */
    private static final int READING_AT_ONCE = 3;

    private final JournalStatusService statusService;
    private final AuthenticationService authenticationService;
    private final Duration lifetime;

    private final Set<JournalStream> streams = ConcurrentHashMap.newKeySet();
    private final Semaphore reading = new Semaphore(READING_AT_ONCE, true);
    private boolean isStopping;

    /**
     * Constructs the service.
     *
     * @param statusService reads what a user may know of a journal
     * @param authenticationService knows who is still signed in
     * @param lifetime how long a connection stays open at most
     */
    public JournalStreams(
            JournalStatusService statusService,
            AuthenticationService authenticationService,
            @Value("${application.journal.stream-lifetime:30m}") Duration lifetime) {
        this.statusService = statusService;
        this.authenticationService = authenticationService;
        this.lifetime = lifetime;
    }

    /**
     * Opens a connection for the current user.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the connection, empty if they have too many already or the server is stopping
     * @throws EntityNotFoundException if the user has no access
     */
    public Optional<SseEmitter> open(Long campaignId, Authentication auth) {
        checkAccess(campaignId, auth);
        Long userId = ((CustomUserDetails) auth.getPrincipal()).getUserId();
        // Without a time limit of its own: the stream knows when to end.
        SseEmitter emitter = new SseEmitter(0L);
        JournalStream stream = new JournalStream(campaignId, userId, emitter,
                () -> readState(campaignId, userId, auth), BEAT, lifetime);
        if (!add(stream, userId)) {
            return Optional.empty();
        }
        Thread.ofVirtual().name("journal-stream-" + campaignId + "-" + userId).start(() -> {
            try {
                stream.run();
            } finally {
                streams.remove(stream);
            }
        });
        return Optional.of(emitter);
    }

    /**
     * After a change to a journal, lets everyone who listens to it look again.
     *
     * @param event the campaign
     */
    @TransactionalEventListener
    void onJournalChanged(JournalChanged event) {
        forEach(stream -> stream.isOfCampaign(event.campaignId()), JournalStream::look);
    }

    /**
     * Passes on the text of a line that everyone reads while it is written.
     *
     * @param event the line
     */
    @TransactionalEventListener
    void onLineTyped(JournalLineTyped event) {
        forEach(stream -> stream.isOfCampaign(event.campaignId()), stream -> stream.pass(event));
    }

    /**
     * Closes the connections of somebody whose place in a campaign has changed. If they still belong to
     * it, their browser opens a new one. The others look again.
     *
     * @param event the campaign and the user
     */
    @TransactionalEventListener
    void onMemberChanged(CampaignMemberChanged event) {
        forEach(stream -> stream.isOfCampaign(event.campaignId()) && stream.isOfUser(event.userId()), this::close);
        forEach(stream -> stream.isOfCampaign(event.campaignId()), JournalStream::look);
    }

    /**
     * Closes all connections of somebody who signed out or was signed out. On devices where they are
     * still signed in, the browser opens a new one.
     *
     * @param event the user
     */
    @TransactionalEventListener
    void onSignedOut(UserSignedOut event) {
        forEach(stream -> stream.isOfUser(event.userId()), this::close);
    }

    /** Closes everything when the server stops. Otherwise it would wait for connections that never end. */
    @EventListener(ContextClosedEvent.class)
    synchronized void stop() {
        isStopping = true;
        forEach(stream -> true, this::close);
    }

    /**
     * Refuses whoever has no access. This happens on another thread because a request that has used the
     * database keeps its database connection until it is answered, and this one is answered for as long
     * as the stream is open.
     */
    private void checkAccess(Long campaignId, Authentication auth) {
        try {
            CompletableFuture.runAsync(() -> statusService.checkAccess(campaignId, auth), Thread::startVirtualThread)
                    .join();
        } catch (CompletionException e) {
            throw e.getCause() instanceof RuntimeException cause ? cause : e;
        }
    }

    /**
     * Reads what the listener may know now. Whether they are still signed in is asked as well, because
     * they can be signed out just before their new connection is known here.
     */
    private JournalStreamState readState(Long campaignId, Long userId, Authentication auth) {
        reading.acquireUninterruptibly();
        try {
            if (!authenticationService.isSignedIn(userId)) {
                throw JournalAccess.notFound();
            }
            return statusService.getStreamState(campaignId, auth);
        } finally {
            reading.release();
        }
    }

    private synchronized boolean add(JournalStream stream, Long userId) {
        if (isStopping || streams.stream().filter(other -> other.isOfUser(userId)).count() >= MOST_PER_USER) {
            return false;
        }
        return streams.add(stream);
    }

    private void close(JournalStream stream) {
        streams.remove(stream);
        stream.close();
    }

    private void forEach(Predicate<JournalStream> isMeant, Consumer<JournalStream> action) {
        streams.stream().filter(isMeant).forEach(action);
    }
}
