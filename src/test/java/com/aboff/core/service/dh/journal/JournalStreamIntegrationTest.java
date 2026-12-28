package com.aboff.core.service.dh.journal;

import com.aboff.core.CoreApplication;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.dto.dh.request.UpdateCampaignFearRequest;
import com.aboff.core.model.dto.dh.request.UpdateCharacterSheetRequest;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalLineRequest;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalPinRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalPingRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalSessionRequest;
import com.aboff.core.model.dto.dh.request.journal.ShowJournalPageRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalAudienceRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalLineRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPictureRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPageRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuthenticationService;
import com.aboff.core.service.dh.CampaignService;
import com.aboff.core.service.dh.CharacterSheetService;
import com.aboff.core.service.live.LiveListener;
import com.aboff.core.service.live.LiveListener.Event;
import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the live connection as browsers use it: over HTTP, with changes that are committed, and with
 * fewer database connections than open streams. It has a database of its own, because nothing is
 * rolled back.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(locations = "classpath:application-test.properties", properties = {
        "spring.datasource.url=jdbc:h2:mem:streams;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.hikari.maximum-pool-size=3",
        "spring.datasource.hikari.connection-timeout=2000"})
@ExtendWith(OutputCaptureExtension.class)
class JournalStreamIntegrationTest {

    /** Stands in everything that no player may hear of. */
    private static final String MARKER = "Zanzibar";

    private static final JournalAudienceDto FOR_GM = new JournalAudienceDto(JournalAudienceKind.GM, null);
    private static final JournalAudienceDto FOR_ALL = new JournalAudienceDto(JournalAudienceKind.ALL, null);

    @LocalServerPort
    private int port;

    @Autowired
    private AuthenticationService authenticationService;

    @Autowired
    private CampaignService campaignService;

    @Autowired
    private JournalPageService pageService;

    @Autowired
    private JournalAudienceService audienceService;

    @Autowired
    private JournalSessionService sessionService;

    @Autowired
    private JournalTableService tableService;

    @Autowired
    private JournalPinService pinService;

    @Autowired
    private JournalPictureService pictureService;

    @Autowired
    private JournalPingService pingService;

    @Autowired
    private JournalStatusService statusService;

    @Autowired
    private CharacterSheetService sheetService;

    @Autowired
    private HikariDataSource dataSource;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final HttpClient http = HttpClient.newHttpClient();
    private final List<LiveListener> listeners = new ArrayList<>();
    private final Map<Long, String> cookies = new HashMap<>();

    private User gameMaster;
    private User sam;
    private User kim;
    private User stranger;
    private Long campaignId;
    private Authentication asGameMaster;
    private int step;

    @BeforeEach
    void setUp() {
        campaignId = inTransaction(fixture -> {
            gameMaster = person(fixture, "gm");
            sam = person(fixture, "sam");
            kim = person(fixture, "kim");
            stranger = person(fixture, "stranger");
            return fixture.campaign("Streams", gameMaster, sam, kim);
        }).getId();
        asGameMaster = auth(gameMaster);
    }

    @AfterEach
    void tearDown() throws Exception {
        for (LiveListener listener : listeners) {
            listener.close();
        }
    }

    // ==================== OPENING ====================

    @Test
    void aStreamBeginsWithTheRevisionOfTheStatus() throws Exception {
        LiveListener listener = listen(sam);

        assertThat(listener.status()).isEqualTo(200);
        assertThat(listener.header("Content-Type")).startsWith("text/event-stream");
        assertThat(listener.header("Cache-Control")).isEqualTo("no-store, no-transform");
        assertThat(listener.next()).isEqualTo(new Event("changed", "{\"revision\":\"%s\"}".formatted(revisionOf(sam))));
        assertThat(listener.raw()).containsPattern("retry:[1-4]\\d{3}\n");
    }

    @Test
    void openStreamsHoldNoDatabaseConnection() throws Exception {
        for (int i = 0; i < 5; i++) {
            assertThat(listen(sam).next().name()).isEqualTo("changed");
            assertThat(listen(kim).next().name()).isEqualTo("changed");
        }

        assertThat(dataSource.getHikariPoolMXBean().getActiveConnections()).isZero();
        assertThat(get("/api/auth/me", sam).statusCode()).isEqualTo(200);
    }

    /** Whether there is such a campaign, was one, or never was. */
    @Test
    void whoeverHasNoAccessGetsTheSameAnswer() throws Exception {
        Long deletedId = inTransaction(fixture -> fixture.campaign("Deleted",
                entityManager.getReference(User.class, gameMaster.getId()),
                entityManager.getReference(User.class, stranger.getId()))).getId();
        campaignService.deleteCampaign(deletedId, asGameMaster);

        for (Long id : List.of(campaignId, deletedId, 999_999_999L)) {
            LiveListener listener = LiveListener.open(url(streamOf(id)), cookie(stranger));
            assertThat(listener.status()).isEqualTo(200);
            assertThat(listener.nextMessage()).isEqualTo("{\"topic\":\"journal:%s\",\"type\":\"gone\"}".formatted(id));
            assertThat(listener.next()).isEqualTo(Event.END);
        }
        assertThat(LiveListener.open(url(streamOf(campaignId)), null).status()).isEqualTo(401);
    }

    /** 204 tells the browser not to come back. Streams nobody reads any more make room again. */
    @Test
    void nobodyHasMoreThanTenStreams() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(listen(sam).next().name()).isEqualTo("changed");
        }
        assertThat(listen(sam).status()).isEqualTo(204);
        assertThat(listen(kim).status()).isEqualTo(200);

        for (LiveListener listener : listeners) {
            listener.close();
        }
        for (int i = 0; listen(sam).status() == 204; i++) {
            assertThat(i).as("tries").isLessThan(100);
            shareNewPage();
            Thread.sleep(50);
        }
    }

    // ==================== CHANGES ====================

    @Test
    void everyoneHearsOfWhatTheyMaySee() throws Exception {
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forGameMaster = listenFromNowOn(gameMaster);

        String pageId = createPage("Harbor");
        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));

        give(JournalItemType.PAGE, pageId, FOR_ALL);
        assertThat(forSam.next()).isEqualTo(new Event("changed", "{\"revision\":\"%s\"}".formatted(revisionOf(sam))));
    }

    @Test
    void everyoneHearsOfTheCampaignAsFarAsItConcernsThem() throws Exception {
        String session = sessionService.startSession(campaignId, new JournalSessionRequest(1, null), asGameMaster).id();
        give(JournalItemType.PAGE, session, FOR_ALL);
        LiveListener forGameMaster = listenFromNowOn(gameMaster);
        LiveListener forSam = listenFromNowOn(sam);

        String invite = campaignService.generateInvite(campaignId, asGameMaster).getToken();
        campaignService.joinViaInvite(invite, auth(stranger));
        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));

        campaignService.updateFear(campaignId, new UpdateCampaignFearRequest(7), asGameMaster);
        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));

        campaignService.endCampaign(campaignId, asGameMaster);
        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));
        assertThat(forSam.next().data()).contains(revisionOf(sam));
    }

    /** Players don't see this session, so all they hear of its end is the table. */
    @Test
    void theEndOfASessionTellsWhoeverSawTheTable() throws Exception {
        String pageId = shareNewPage();
        sessionService.startSession(campaignId, new JournalSessionRequest(1, null), asGameMaster);
        LiveListener player = listenFromNowOn(sam);
        tableService.show(campaignId, new ShowJournalPageRequest(pageId, false, null, null), asGameMaster);
        assertThat(player.next().name()).isEqualTo("changed");

        sessionService.endSession(campaignId, asGameMaster);

        assertThat(player.next()).isEqualTo(new Event("changed", "{\"revision\":\"%s\"}".formatted(revisionOf(sam))));
        sessionService.startSession(campaignId, new JournalSessionRequest(2, null), asGameMaster);
        sessionService.endSession(campaignId, asGameMaster);
        player.hearsNothing();
    }

    // ==================== THE LIVE LINE ====================

    @Test
    void playersReadTheLineWhileItIsWritten() throws Exception {
        String lineId = startLiveLine("T");
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forGameMaster = listenFromNowOn(gameMaster);

        type(lineId, "The river", true);
        Event typed = forSam.next();
        assertThat(typed.name()).isEqualTo("line");
        assertThat((String) JsonPath.read(typed.data(), "$.lineId")).isEqualTo(lineId);
        assertThat((String) JsonPath.read(typed.data(), "$.text")).isEqualTo("The river");
        assertThat((Boolean) JsonPath.read(typed.data(), "$.live")).isTrue();
        assertThat(typed.data()).as("stamps are for game masters").doesNotContain("stamp");

        type(lineId, "The river runs", false);
        Event last = forSam.next();
        if (last.name().equals("line")) {
            assertThat((Boolean) JsonPath.read(last.data(), "$.live")).isFalse();
            last = forSam.next();
        }
        assertThat(last.data()).contains(revisionOf(sam));
        assertThat(forGameMaster.next().name()).isEqualTo("changed");
    }

    /**
     * After each hidden change the game master types on the live line, which all players hear. So if the
     * line is the next thing they hear, there was nothing before it.
     */
    @Test
    void nobodyHearsThatSomethingHiddenHasChanged() throws Exception {
        String lineId = startLiveLine("T");
        String openPage = shareNewPage();
        LiveListener forKim = listenFromNowOn(kim);
        LiveListener forSam = listenFromNowOn(sam);

        String hiddenPage = createPage(MARKER);
        assertNextIsTheLine(lineId, "[words](page:%s)".formatted(hiddenPage), forKim, forSam);

        pageService.updatePage(campaignId, hiddenPage, new UpdateJournalPageRequest(
                0, JournalPageKind.OTHER, MARKER, MARKER, null, null, null, List.of(), null), asGameMaster);
        assertNextIsTheLine(lineId, "[words](page:%s \"%s\")".formatted(hiddenPage, MARKER), forKim, forSam);

        String hiddenPart = pageService.updatePage(campaignId, openPage, new UpdateJournalPageRequest(
                0, JournalPageKind.OTHER, "Harbor", "Harbor", null, null, null,
                List.of(new UpdateJournalPageRequest.Part(null, MARKER, MARKER, FOR_GM, null)), null), asGameMaster)
                .parts().getFirst().id();
        assertNextIsTheLine(lineId, "words and page:%s".formatted(hiddenPage), forKim, forSam);

        String hiddenLine = sessionService.addLine(campaignId,
                new CreateJournalLineRequest(MARKER, FOR_GM, false, null), asGameMaster).line().id();
        assertNextIsTheLine(lineId, "[words](page:%s".formatted(hiddenPage), forKim, forSam);
        type(hiddenLine, MARKER + " is typed", true);
        assertNextIsTheLine(lineId, "after typing on a hidden line", forKim, forSam);

        campaignService.updateFear(campaignId, new UpdateCampaignFearRequest(7), asGameMaster);
        assertNextIsTheLine(lineId, "words", forKim, forSam);

        give(JournalItemType.PART, hiddenPart,
                new JournalAudienceDto(JournalAudienceKind.SOME, List.of(sam.getId())));
        assertThat(forSam.next().data()).contains(revisionOf(sam));
        assertNextIsTheLine(lineId, "words once more", forKim, forSam);

        pageService.deletePage(campaignId, hiddenPage, asGameMaster);
        assertNextIsTheLine(lineId, "words at last", forKim, forSam);

        for (LiveListener listener : List.of(forKim, forSam)) {
            assertThat(listener.raw()).contains("words at last")
                    .doesNotContain(MARKER, hiddenPage, hiddenPart, hiddenLine, "stamp");
        }
    }

    /** A sheet doesn't announce this, so it must not wait for a hidden change to be told. */
    @Test
    void aChangedCharacterDoesNotGiveAHiddenChangeAway() throws Exception {
        Long sheetId = storeCharacter();
        createPageOf(sheetId);
        String lineId = startLiveLine("T");
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forKim = listenFromNowOn(kim);
        String before = revisionOf(kim);

        sheetService.updateCharacterSheet(sheetId,
                UpdateCharacterSheetRequest.builder().name("Maren the brave").build(), auth(sam));
        inTransaction(_ -> entityManager.createQuery("UPDATE CharacterSheet s SET s.level = 4 WHERE s.id = :id")
                .setParameter("id", sheetId).executeUpdate());
        createPage(MARKER);

        assertNextIsTheLine(lineId, "words", forSam, forKim);
        assertThat(revisionOf(kim)).isNotEqualTo(before);
    }

    /** The page stays under the same title, but isn't about a character any more. */
    @Test
    void aDeletedCharacterDoesNotGiveAHiddenChangeAway() throws Exception {
        Long sheetId = storeCharacter();
        give(JournalItemType.PAGE, createPageOf(sheetId), FOR_ALL);
        String lineId = startLiveLine("T");
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forKim = listenFromNowOn(kim);

        sheetService.deleteCharacterSheet(sheetId, auth(sam));
        createPage(MARKER);

        assertNextIsTheLine(lineId, "words", forSam, forKim);
    }

    /** Players don't see an empty line any more after 30 seconds, but nothing announces that. */
    @Test
    void aLiveLineThatIsLeftEmptyDoesNotGiveAHiddenChangeAway() throws Exception {
        String lineId = startLiveLine("T");
        LiveListener forSam = listenFromNowOn(sam);
        assertNextIsTheLine(lineId, "", forSam);

        inTransaction(_ -> entityManager
                .createQuery("UPDATE JournalState s SET s.liveAt = :then WHERE s.campaignId = :id")
                .setParameter("then", LocalDateTime.now().minusSeconds(31))
                .setParameter("id", campaignId).executeUpdate());
        createPage(MARKER);
        assertNextIsTheLine(lineId, "words", forSam);
        createPage(MARKER);
        assertNextIsTheLine(lineId, "more words", forSam);
    }

    /** Also not of the page a pin leads to, though they see the pin. */
    @Test
    void nobodyHearsThatAHiddenPinHasChanged() throws Exception {
        String lineId = startLiveLine("T");
        String mapId = shareNewMap();
        String hiddenPage = createPage(MARKER);
        String otherHiddenPage = createPage(MARKER);
        String openPin = addPin(mapId, "The inn", hiddenPage);
        give(JournalItemType.PIN, openPin, FOR_ALL);
        LiveListener forKim = listenFromNowOn(kim);
        LiveListener forSam = listenFromNowOn(sam);

        String hiddenPin = addPin(mapId, MARKER, null);
        assertNextIsTheLine(lineId, "added", forKim, forSam);
        pinService.updatePin(campaignId, hiddenPin,
                new JournalPinRequest(0.123456789, 0.1, MARKER, null, hiddenPage, null), asGameMaster);
        assertNextIsTheLine(lineId, "moved", forKim, forSam);
        pinService.updatePin(campaignId, openPin,
                new JournalPinRequest(0.5, 0.5, "The inn", null, otherHiddenPage, null), asGameMaster);
        assertNextIsTheLine(lineId, "leads elsewhere", forKim, forSam);
        pageService.deletePage(campaignId, otherHiddenPage, asGameMaster);
        assertNextIsTheLine(lineId, "leads nowhere", forKim, forSam);

        give(JournalItemType.PIN, hiddenPin, new JournalAudienceDto(JournalAudienceKind.SOME, List.of(sam.getId())));
        assertThat(forSam.next().data()).contains(revisionOf(sam));
        assertNextIsTheLine(lineId, "given to Sam", forKim, forSam);
        pinService.deletePin(campaignId, hiddenPin, asGameMaster);
        assertThat(forSam.next().data()).contains(revisionOf(sam));
        assertNextIsTheLine(lineId, "deleted", forKim, forSam);

        assertThat(forKim.raw()).contains("deleted")
                .doesNotContain(MARKER, hiddenPin, hiddenPage, otherHiddenPage, "0.123456789");
    }

    /** They read no titles of pictures. */
    @Test
    void playersDoNotHearThatAPictureHasAnotherTitle() throws Exception {
        String lineId = startLiveLine("T");
        String pictureId = pageService.getPage(campaignId, shareNewMap(), asGameMaster).picture().id();
        LiveListener forGameMaster = listenFromNowOn(gameMaster);
        LiveListener forSam = listenFromNowOn(sam);

        pictureService.updatePicture(campaignId, pictureId, new UpdateJournalPictureRequest(MARKER), asGameMaster);

        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));
        assertNextIsTheLine(lineId, "renamed", forSam);
    }

    // ==================== PINGS ====================

    /** Nothing but the pings arrives, so none of them looks like a change. */
    @Test
    void whoeverSeesTheMapSeesThePing() throws Exception {
        String mapForAll = shareNewMap();
        String mapForSam = createMap();
        give(JournalItemType.PAGE, mapForSam, new JournalAudienceDto(JournalAudienceKind.SOME, List.of(sam.getId())));
        LiveListener forGameMaster = listenFromNowOn(gameMaster);
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forKim = listenFromNowOn(kim);

        ping(mapForSam, sam);
        ping(mapForAll, gameMaster);

        for (LiveListener listener : List.of(forGameMaster, forSam)) {
            assertThat(listener.next()).isEqualTo(pingOf(mapForSam, sam.getUsername()));
        }
        for (LiveListener listener : List.of(forGameMaster, forSam, forKim)) {
            assertThat(listener.next()).isEqualTo(pingOf(mapForAll, "GM"));
        }
        assertThat(forKim.raw()).doesNotContain(mapForSam, sam.getUsername());
    }

    @Test
    void nobodySeesAPingOnAMapThatWasHidden() throws Exception {
        String lineId = startLiveLine("T");
        String mapId = shareNewMap();
        LiveListener forSam = listenFromNowOn(sam);

        give(JournalItemType.PAGE, mapId, FOR_GM);
        ping(mapId, gameMaster);

        assertThat(forSam.next().name()).isEqualTo("changed");
        assertNextIsTheLine(lineId, "words", forSam);
        assertThatThrownBy(() -> ping(mapId, sam)).isInstanceOf(EntityNotFoundException.class);
    }

    /** With this a stream drops a text that waits after its line was hidden. */
    @Test
    void aHiddenLineIsNotTheLiveLineAnyMore() {
        String lineId = startLiveLine("T");
        assertThat(statusService.getStreamState(campaignId, auth(sam)).liveLineId()).isEqualTo(lineId);

        give(JournalItemType.PART, lineId, FOR_GM);

        assertThat(statusService.getStreamState(campaignId, auth(sam)).liveLineId()).isNull();
    }

    // ==================== THE END ====================

    @Test
    void whoeverIsKickedHearsNothingMore() throws Exception {
        String lineId = startLiveLine("T");
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forKim = listenFromNowOn(kim);

        campaignService.kickPlayer(campaignId, sam.getId(), asGameMaster);
        type(lineId, "Without them", true);

        assertThat(forSam.next()).isEqualTo(Event.END);
        assertHasNoAccess(listen(sam));
        assertThat(forKim.next().name()).isEqualTo("line");
    }

    @Test
    void gameMastersHearWhenAPlayerLeaves() throws Exception {
        LiveListener forGameMaster = listenFromNowOn(gameMaster);

        campaignService.leaveCampaign(campaignId, auth(sam));

        assertThat(forGameMaster.next().data()).contains(revisionOf(gameMaster));
    }

    @Test
    void whoeverBecomesAGameMasterGetsANewStream() throws Exception {
        LiveListener forSam = listenFromNowOn(sam);

        campaignService.addGameMaster(campaignId, sam.getId(), asGameMaster);

        assertThat(forSam.next()).isEqualTo(Event.END);
        assertThat(listen(sam).next().data()).contains(revisionOf(sam));
    }

    @Test
    void signingOutEndsTheStreamsOfThatUser() throws Exception {
        LiveListener forSam = listenFromNowOn(sam);
        LiveListener forKim = listenFromNowOn(kim);

        assertThat(send(HttpRequest.newBuilder().POST(HttpRequest.BodyPublishers.noBody()), "/api/auth/logout", sam)
                .statusCode()).isEqualTo(204);

        assertThat(forSam.next()).isEqualTo(Event.END);
        assertThat(listen(sam).status()).isEqualTo(401);
        shareNewPage();
        assertThat(forKim.next().name()).isEqualTo("changed");
    }

    /** Banning and deleting an account do this. */
    @Test
    void endingAllSignInsEndsTheStreams() throws Exception {
        LiveListener forSam = listenFromNowOn(sam);

        authenticationService.invalidateAllUserTokens(sam.getId());

        assertThat(forSam.next()).isEqualTo(Event.END);
    }

    @Test
    void aDeletedCampaignEndsTheStreams() throws Exception {
        LiveListener forSam = listenFromNowOn(sam);

        campaignService.deleteCampaign(campaignId, asGameMaster);

        assertHasNoAccess(forSam);
        assertHasNoAccess(listen(sam));
    }

    /** Neither the server's end nor a reader who leaves is an error, and the login isn't asked for again. */
    @Test
    void theEndOfAStreamIsNoErrorInTheLog(CapturedOutput log) throws Exception {
        LiveListener ended = listenFromNowOn(sam);
        LiveListener left = listenFromNowOn(kim);

        authenticationService.invalidateAllUserTokens(sam.getId());
        assertThat(ended.next()).isEqualTo(Event.END);
        left.close();
        // Sending fails only once the other side has answered that it is gone.
        for (int i = 0; i < 5; i++) {
            shareNewPage();
            Thread.sleep(100);
        }

        assertThat(log.getOut()).doesNotContain("AuthorizationDenied", "Unexpected error", " ERROR ");
    }

    /** Starts a server of its own, because this one is needed by the other tests. */
    @Test
    void openStreamsDoNotHoldUpTheEndOfTheServer() throws Exception {
        ConfigurableApplicationContext server = SpringApplication.run(CoreApplication.class,
                "--spring.config.additional-location=classpath:application-test.properties", "--server.port=0",
                "--spring.datasource.url=jdbc:h2:mem:stopping;DB_CLOSE_DELAY=-1;MODE=PostgreSQL");
        LiveListener listener;
        try (server) {
            EntityManager entities = server.getBean(EntityManager.class);
            User player = new TransactionTemplate(server.getBean(PlatformTransactionManager.class)).execute(status -> {
                JournalFixture fixture = new JournalFixture(entities);
                User person = person(fixture, "player");
                campaignId = fixture.campaign("Stopping", person(fixture, "gm"), person).getId();
                return person;
            });
            String token = server.getBean(AuthenticationService.class)
                    .issueToken(player, "test", "test", "127.0.0.1").getToken();
            listener = LiveListener.open("http://127.0.0.1:%s%s".formatted(
                    server.getEnvironment().getProperty("local.server.port"), streamOf(campaignId)),
                    "AUTH_TOKEN=" + token);
            listeners.add(listener);
            assertThat(listener.next().name()).isEqualTo("changed");

            long start = System.nanoTime();
            server.close();
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        }
        assertThat(listener.next()).isEqualTo(Event.END);
    }

    // ==================== HELPERS ====================

    private LiveListener listen(User user) throws Exception {
        LiveListener listener = LiveListener.open(url(streamOf(campaignId)), cookie(user));
        listeners.add(listener);
        return listener;
    }

    /** Listens, and takes the first event away that every stream begins with. */
    private LiveListener listenFromNowOn(User user) throws Exception {
        LiveListener listener = listen(user);
        assertThat(listener.next().name()).isEqualTo("changed");
        return listener;
    }

    private static void assertHasNoAccess(LiveListener listener) throws Exception {
        assertThat(listener.next()).isEqualTo(new Event("gone", ""));
        assertThat(listener.next()).isEqualTo(Event.END);
    }

    private void assertNextIsTheLine(String lineId, String text, LiveListener... players) throws Exception {
        type(lineId, text, true);
        for (LiveListener player : players) {
            assertThat(player.next().name()).as("before: %s", text).isEqualTo("line");
        }
    }

    private String startLiveLine(String text) {
        sessionService.startSession(campaignId, new JournalSessionRequest(1, null), asGameMaster);
        return sessionService.addLine(campaignId, new CreateJournalLineRequest(text, FOR_ALL, true, null), asGameMaster)
                .line().id();
    }

    private void type(String lineId, String text, boolean isLive) {
        sessionService.updateLine(campaignId, lineId, new UpdateJournalLineRequest(text, isLive, ++step, null), asGameMaster);
    }

    /** Makes a page for game masters only. */
    private String createPage(String title) {
        return pageService.createPage(campaignId, new CreateJournalPageRequest(JournalPageKind.OTHER, title, title,
                null, null, null, null), asGameMaster).id();
    }

    /** Stores a character of Sam's in the campaign. */
    private Long storeCharacter() {
        return inTransaction(fixture -> {
            CharacterSheet maren = fixture.sheet("Maren", entityManager.getReference(User.class, sam.getId()));
            entityManager.find(Campaign.class, campaignId).getPlayerCharacters().add(maren);
            return maren;
        }).getId();
    }

    private String createPageOf(Long sheetId) {
        return pageService.createPage(campaignId, new CreateJournalPageRequest(
                JournalPageKind.CHARACTER, null, null, null, sheetId, null, null), asGameMaster).id();
    }

    private String createMap() {
        String pictureId = inTransaction(fixture ->
                fixture.picture(entityManager.getReference(Campaign.class, campaignId), "Harbor")).getId();
        return pageService.createPage(campaignId, new CreateJournalPageRequest(JournalPageKind.MAP, "Harbor", null,
                pictureId, null, null, null), asGameMaster).id();
    }

    private String shareNewMap() {
        String mapId = createMap();
        give(JournalItemType.PAGE, mapId, FOR_ALL);
        return mapId;
    }

    /** Sets a pin for game masters only. */
    private String addPin(String mapId, String label, String linkPageId) {
        return pinService.addPin(campaignId, mapId, new JournalPinRequest(0.5, 0.5, label, null, linkPageId, null), asGameMaster)
                .id();
    }

    private void ping(String mapId, User user) {
        pingService.ping(campaignId, mapId, new JournalPingRequest(0.25, 0.75), auth(user));
    }

    private static Event pingOf(String mapId, String name) {
        return new Event("ping", "{\"pageId\":\"%s\",\"x\":0.25,\"y\":0.75,\"name\":\"%s\"}".formatted(mapId, name));
    }

    private String shareNewPage() {
        String pageId = createPage("Harbor");
        give(JournalItemType.PAGE, pageId, FOR_ALL);
        return pageId;
    }

    private void give(JournalItemType type, String id, JournalAudienceDto audience) {
        audienceService.change(campaignId, new UpdateJournalAudienceRequest(type, id, audience, false, null, null), asGameMaster);
    }

    private String revisionOf(User user) throws Exception {
        return JsonPath.read(get("/api/dh/campaigns/" + campaignId + "/journal/status", user).body(), "$.revision");
    }

    private HttpResponse<String> get(String path, User user) throws Exception {
        return send(HttpRequest.newBuilder().GET(), path, user);
    }

    private HttpResponse<String> send(HttpRequest.Builder request, String path, User user) throws Exception {
        return http.send(request.uri(URI.create(url(path))).header("Cookie", cookie(user)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** One sign-in for each user. */
    private String cookie(User user) {
        return cookies.computeIfAbsent(user.getId(), id -> "AUTH_TOKEN="
                + authenticationService.issueToken(user, "test", "test", "127.0.0.1").getToken());
    }

    private static Authentication auth(User user) {
        return new TestingAuthenticationToken(new CustomUserDetails(user), null);
    }

    private static String streamOf(Long campaignId) {
        return "/api/live?on=journal:" + campaignId;
    }

    private String url(String path) {
        return "http://127.0.0.1:" + port + path;
    }

    private static User person(JournalFixture fixture, String name) {
        return fixture.person(name + "-" + UUID.randomUUID().toString().substring(0, 8), Role.USER);
    }

    private <T> T inTransaction(Function<JournalFixture, T> work) {
        return new TransactionTemplate(transactionManager)
                .execute(status -> work.apply(new JournalFixture(entityManager)));
    }
}
