package com.aboff.core.service.live;

import com.aboff.core.event.CampaignMemberChanged;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.AuthenticationService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests the live connection over HTTP with two made-up features, which add themselves without a change
 * to anything else.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application-test.properties", properties =
        "spring.datasource.url=jdbc:h2:mem:live;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
class LiveIntegrationTest {

    private static final LiveTopic BOARD = new LiveTopic("board", 1L);

    /** Something that is written on a board, for the transaction it is published in. */
    private record BoardWiped() {
    }

    private record BoardWashed() {
    }

    /** A board with one side everyone sees and one nobody does. There is only the first one. */
    static class Board implements LiveFeature {

        private final LiveConnections liveConnections;
        private volatile String front;
        private volatile String back;

        Board(LiveConnections liveConnections) {
            this.liveConnections = liveConnections;
        }

        @Override
        public String name() {
            return "board";
        }

        @Override
        public LiveView look(Long id, Authentication auth) {
            if (id != 1) {
                throw new EntityNotFoundException("Not found");
            }
            String known = front;
            return new LiveView() {
                @Override
                public Object known() {
                    return known;
                }

                @Override
                public Object message() {
                    return Map.of("front", known);
                }

                @Override
                public boolean allows(Object data) {
                    return true;
                }
            };
        }

        void writeOnFront(String text) {
            front = text;
            liveConnections.look(BOARD);
        }

        void writeOnBack(String text) {
            back = text;
            liveConnections.look(BOARD);
        }

        @EventListener
        void onWiped(BoardWiped event) {
            writeOnFront("wiped");
        }

        @TransactionalEventListener
        void onWashed(BoardWashed event) {
            writeOnFront("washed");
        }
    }

    /** Never works. */
    static class Broken implements LiveFeature {

        @Override
        public String name() {
            return "broken";
        }

        @Override
        public LiveView look(Long id, Authentication auth) {
            throw new IllegalStateException("A mistake in a new feature");
        }
    }

    @TestConfiguration
    static class Features {

        @Bean
        Board board(LiveConnections liveConnections) {
            return new Board(liveConnections);
        }

        @Bean
        Broken broken() {
            return new Broken();
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private Board board;

    @Autowired
    private LiveConnections liveConnections;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<LiveListener> listeners = new ArrayList<>();
    private User sam;
    private String cookie;

    @BeforeEach
    void setUp() {
        String name = "sam-" + UUID.randomUUID().toString().substring(0, 8);
        sam = userRepository.save(
                User.builder().username(name).email(name + "@example.test").role(Role.USER).build());
        cookie = "AUTH_TOKEN=" + authenticationService.issueToken(sam, "test", "test", "127.0.0.1").getToken();
        board.front = "empty";
    }

    @AfterEach
    void tearDown() throws Exception {
        for (LiveListener listener : listeners) {
            listener.close();
        }
    }

    // ==================== OPENING ====================

    @ParameterizedTest
    @ValueSource(strings = {"", "?on=", "?on=board", "?on=board:x", "?on=board:1,", "?on=board:1,board",
            "?on=t:1,t:2,t:3,t:4,t:5,t:6,t:7,t:8,t:9,t:10,t:11"})
    void withoutOneToTenTopicsThereIsNoConnection(String query) throws Exception {
        LiveListener listener = open(query);

        assertThat(listener.status()).isEqualTo(400);
        assertThat(listener.nextMessage()).isEqualTo(LiveListener.END);
        assertThat(listener.header("Content-Type")).isEmpty();
    }

    @Test
    void tenTopicsAreFine() throws Exception {
        String unknown = IntStream.rangeClosed(1, 9).mapToObj(id -> "t:" + id).collect(joining(","));

        LiveListener listener = open("?on=board:1," + unknown + ",board:1");

        assertThat(listener.status()).isEqualTo(200);
    }

    @Test
    void nobodyListensWithoutSigningIn() throws Exception {
        assertThat(LiveListener.open(url("?on=board:1"), null).status()).isEqualTo(401);
    }

    // ==================== SEVERAL FEATURES ====================

    @Test
    void eachTopicOfAConnectionHasItsOwnFate() throws Exception {
        LiveListener listener = open("?on=board:1,board:2,dice-rolls2:1,broken:1");

        assertThat(List.of(listener.nextMessage(), listener.nextMessage(), listener.nextMessage(),
                listener.nextMessage())).containsExactlyInAnyOrder(
                "{\"topic\":\"board:1\",\"type\":\"changed\",\"data\":{\"front\":\"empty\"}}",
                "{\"topic\":\"board:2\",\"type\":\"gone\"}",
                "{\"topic\":\"dice-rolls2:1\",\"type\":\"gone\"}",
                "{\"topic\":\"broken:1\",\"type\":\"lost\"}");
        board.writeOnFront("still here");
        assertThat(listener.nextMessage()).contains("still here");
    }

    @Test
    void aConnectionWithoutAnyTopicLeftEnds() throws Exception {
        LiveListener listener = open("?on=board:2,broken:1");

        listener.nextMessage();
        listener.nextMessage();
        assertThat(listener.nextMessage()).isEqualTo(LiveListener.END);
    }

    // ==================== CHANGES ====================

    /** What every feature has to show: something visible, something hidden, something visible. */
    @Test
    void theReaderHearsTheFirstAndTheThird() throws Exception {
        LiveListener listener = listenToTheBoard();

        board.writeOnFront("one");
        assertThat(listener.next().data()).contains("one");
        board.writeOnBack("two");
        listener.hearsNothing();
        board.writeOnFront("three");
        assertThat(listener.next().data()).contains("three");
    }

    @Test
    void everyLetterArrivesAsItIs() throws Exception {
        LiveListener listener = listenToTheBoard();

        liveConnections.pass(BOARD, LiveMessage.latest("words", "a", 1, "Übung\n\"\uD83C\uDFB2\" data: x"));

        assertThat(listener.next())
                .isEqualTo(new LiveListener.Event("words", "\"Übung\\n\\\"\uD83C\uDFB2\\\" data: x\""));
    }

    @Test
    void nobodyLooksOrHearsAnythingBeforeTheCommit() throws Exception {
        LiveListener listener = listenToTheBoard();

        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> {
            board.writeOnFront("early");
            liveConnections.pass(BOARD, LiveMessage.latest("words", "a", 1, "early words"));
            sleep(300);
            assertThat(listener.raw()).doesNotContain("early");
        });

        assertThat(listener.next().data()).contains("early");
        assertThat(listener.next().data()).contains("early words");
    }

    @Test
    void nobodyLooksOrHearsAnythingAfterARollback() throws Exception {
        LiveListener listener = listenToTheBoard();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            board.writeOnFront("taken back");
            liveConnections.pass(BOARD, LiveMessage.latest("words", "a", 1, "taken back"));
            status.setRollbackOnly();
        });
        sleep(300);
        board.writeOnFront("later");

        assertThat(listener.next().data()).contains("later");
    }

    @Test
    void lookingWorksInBothKindsOfListeners() throws Exception {
        LiveListener listener = listenToTheBoard();

        for (Object event : List.of(new BoardWiped(), new BoardWashed())) {
            new TransactionTemplate(transactionManager).executeWithoutResult(_ -> eventPublisher.publishEvent(event));
            assertThat(listener.next().data()).contains(event instanceof BoardWiped ? "wiped" : "washed");
        }
    }

    @Test
    void lookingWorksInACallbackAfterTheCommit() throws Exception {
        LiveListener listener = listenToTheBoard();

        new TransactionTemplate(transactionManager).executeWithoutResult(_ ->
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        board.writeOnFront("cleaned up");
                    }
                }));

        assertThat(listener.next().data()).contains("cleaned up");
    }

    /** Though the board was written on first, and after the commit something else takes its time. */
    @Test
    void whoeverLosesTheirPlaceHearsNothingOfTheSameChange() throws Exception {
        Campaign campaign = campaignRepository.save(
                Campaign.builder().name("Boards").creator(sam).gameMasters(Set.of(sam)).build());
        LiveListener listener = listenToTheBoard();

        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> {
            board.writeOnFront("without them");
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    sleep(300);
                }
            });
            eventPublisher.publishEvent(new CampaignMemberChanged(campaign.getId(), sam.getId()));
        });

        assertThat(listener.nextMessage()).isEqualTo(LiveListener.END);
    }

    // ==================== HELPERS ====================

    private LiveListener listenToTheBoard() throws Exception {
        LiveListener listener = open("?on=board:1");
        assertThat(listener.next().data()).contains("empty");
        return listener;
    }

    private LiveListener open(String query) throws Exception {
        LiveListener listener = LiveListener.open(url(query), cookie);
        listeners.add(listener);
        return listener;
    }

    private String url(String query) {
        return "http://127.0.0.1:" + port + "/api/live" + query;
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
