package com.aboff.core.service.live;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuthenticationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;

/**
 * Unit tests for {@link LiveConnections}, with a made-up feature. What browsers see of it is in
 * {@link LiveIntegrationTest}.
 */
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@Timeout(10)
class LiveConnectionsTest {

    private static final Set<LiveTopic> WEATHER = Set.of(new LiveTopic("weather", 1L));

    @Mock
    private AuthenticationService authenticationService;

    private final AtomicInteger looks = new AtomicInteger();
    private final Semaphore mayGoOn = new Semaphore(1_000);
    private LiveConnections connections;

    private class Weather implements LiveFeature {

        @Override
        public String name() {
            return "weather";
        }

        @Override
        public LiveView look(Long id, Authentication auth) {
            looks.incrementAndGet();
            mayGoOn.acquireUninterruptibly();
            return () -> "rain";
        }
    }

    @BeforeEach
    void setUp() {
        lenient().when(authenticationService.isSignedIn(anyLong())).thenReturn(true);
        connections = new LiveConnections(List.of(new Weather()), authenticationService, new JsonMapper(),
                Duration.ofMinutes(5));
    }

    @AfterEach
    void tearDown() {
        connections.stop();
    }

    /** They signed out while the request was on its way, too early for the connection to be closed by it. */
    @Test
    void endsAtOnceForSomebodyWhoIsNotSignedInAnyMore() throws Exception {
        lenient().when(authenticationService.isSignedIn(7L)).thenReturn(false);

        awaitEnd(connections.open(WEATHER, auth(7)).orElseThrow());
        assertThat(looks).hasValue(0);
    }

    @Test
    void looksForThreeAtOnceOnly() throws Exception {
        mayGoOn.drainPermits();

        for (long userId = 1; userId <= 20; userId++) {
            assertThat(connections.open(WEATHER, auth(userId))).isPresent();
        }
        awaitLooks(3);
        // Time in which a fourth would show itself.
        Thread.sleep(300);
        assertThat(looks).hasValue(3);

        mayGoOn.release(20);
        awaitLooks(20);
    }

    @Test
    void warnsOfALookThatTakesLong(CapturedOutput log) throws Exception {
        mayGoOn.drainPermits();
        connections.open(WEATHER, auth(7));
        awaitLooks(1);
        Thread.sleep(1_100);
        assertThat(log.getOut()).doesNotContain("weather:1");

        mayGoOn.release(1_000);

        for (int i = 0; !log.getOut().contains("weather:1"); i++) {
            assertThat(i).as("tries").isLessThan(100);
            Thread.sleep(20);
        }
        assertThat(log.getOut()).containsPattern(" WARN .*weather:1 took \\d{4} ms");
    }

    @Test
    void theServerDoesNotStartWithTwoFeaturesOfTheSameName() {
        ApplicationContextRunner server = new ApplicationContextRunner()
                .withInitializer(context -> context.getBeanFactory()
                        .setConversionService(ApplicationConversionService.getSharedInstance()))
                .withBean(AuthenticationService.class, () -> authenticationService)
                .withBean(JsonMapper.class)
                .withBean("weather", LiveFeature.class, Weather::new)
                .withUserConfiguration(LiveConnections.class);

        server.run(context -> assertThat(context).hasNotFailed());
        server.withBean("otherWeather", LiveFeature.class, Weather::new)
                .run(context -> assertThat(context).getFailure().hasMessageContaining("have the name \"weather\""));
    }

    @Test
    void whenTheServerStopsAllEndAndNoneBegins() throws Exception {
        SseEmitter one = connections.open(WEATHER, auth(7)).orElseThrow();
        SseEmitter another = connections.open(WEATHER, auth(8)).orElseThrow();

        connections.stop();

        awaitEnd(one);
        awaitEnd(another);
        assertThat(connections.open(WEATHER, auth(7))).isEmpty();
    }

    private void awaitLooks(int count) throws InterruptedException {
        for (int i = 0; looks.get() < count; i++) {
            assertThat(i).as("tries").isLessThan(100);
            Thread.sleep(20);
        }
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
