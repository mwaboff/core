package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuthenticationService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;

/**
 * Unit tests for {@link JournalStreams}. What browsers see of it is in
 * {@link JournalStreamIntegrationTest}.
 */
@ExtendWith(MockitoExtension.class)
@Timeout(10)
class JournalStreamsTest {

    private static final Long CAMPAIGN = 1L;

    @Mock
    private JournalStatusService statusService;

    @Mock
    private AuthenticationService authenticationService;

    private JournalStreams streams;

    @BeforeEach
    void setUp() {
        lenient().when(authenticationService.isSignedIn(anyLong())).thenReturn(true);
        lenient().when(statusService.getStreamState(anyLong(), any()))
                .thenReturn(new JournalStreamState(true, "r1", "r1", null));
        streams = new JournalStreams(statusService, authenticationService, Duration.ofMinutes(5));
    }

    @AfterEach
    void tearDown() {
        streams.stop();
    }

    @Test
    void passesARefusalOnAsItIs() {
        doThrow(new EntityNotFoundException("Not found")).when(statusService).checkAccess(any(), any());

        assertThatThrownBy(() -> streams.open(CAMPAIGN, auth(7))).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void passesAFailureOnAsItIs() {
        doThrow(new QueryTimeoutException("Slow")).when(statusService).checkAccess(any(), any());

        assertThatThrownBy(() -> streams.open(CAMPAIGN, auth(7))).isInstanceOf(QueryTimeoutException.class);
    }

    /** They signed out while the request was on its way, too early for the stream to be closed by it. */
    @Test
    void endsAtOnceForSomebodyWhoIsNotSignedInAnyMore() throws Exception {
        lenient().when(authenticationService.isSignedIn(7L)).thenReturn(false);

        awaitEnd(streams.open(CAMPAIGN, auth(7)).orElseThrow());
    }

    @Test
    void readsForThreeAtOnceOnly() throws Exception {
        AtomicInteger reading = new AtomicInteger();
        Semaphore mayGoOn = new Semaphore(0);
        lenient().when(statusService.getStreamState(anyLong(), any())).thenAnswer(_ -> {
            reading.incrementAndGet();
            mayGoOn.acquire();
            return new JournalStreamState(true, "r1", "r1", null);
        });

        for (long userId = 1; userId <= 20; userId++) {
            assertThat(streams.open(CAMPAIGN, auth(userId))).isPresent();
        }
        Thread.sleep(300);
        assertThat(reading).hasValue(3);

        mayGoOn.release(20);
        for (int i = 0; reading.get() < 20; i++) {
            assertThat(i).as("tries").isLessThan(100);
            Thread.sleep(20);
        }
    }

    @Test
    void whenTheServerStopsAllEndAndNoneBegins() throws Exception {
        SseEmitter one = streams.open(CAMPAIGN, auth(7)).orElseThrow();
        SseEmitter another = streams.open(2L, auth(8)).orElseThrow();

        streams.stop();

        awaitEnd(one);
        awaitEnd(another);
        assertThat(streams.open(CAMPAIGN, auth(7))).isEmpty();
    }

    /** A connection that has ended takes nothing more. */
    private static void awaitEnd(SseEmitter emitter) throws Exception {
        for (int i = 0; i < 100; i++) {
            try {
                emitter.send("");
            } catch (IllegalStateException e) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("Still open");
    }

    private static Authentication auth(long userId) {
        User user = User.builder().id(userId).username("user" + userId).role(Role.USER).build();
        return new TestingAuthenticationToken(new CustomUserDetails(user), null);
    }
}
