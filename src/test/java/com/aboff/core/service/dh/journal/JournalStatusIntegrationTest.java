package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalSeen;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalRequests.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the status, the news, the last session and the search of a journal.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalStatusIntegrationTest {

    private static final String CAMPAIGN = "/api/dh/campaigns/{campaignId}";
    private static final String JOURNAL = CAMPAIGN + "/journal";
    private static final String STATUS = JOURNAL + "/status";
    private static final String SEEN = JOURNAL + "/pages/{pageId}/seen";
    private static final String UNKNOWN_ID = "zzzzzzzzzzzz";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    private JournalFixture fixture;
    private JournalRequests requests;
    private User gameMaster;
    private User sam;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("status-gm", Role.USER);
        sam = fixture.person("status-sam", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam);
        requests = new JournalRequests(mockMvc, fixture, campaign, gameMaster);
    }

    // ==================== status ====================

    @Test
    void theStatusIsSmall() throws Exception {
        String revision = revisionFor(sam);

        requests.as(sam, get(STATUS, campaign.getId())).andExpect(status().isOk()).andExpect(content().json("""
                { "role": "PLAYER", "revision": "%s", "hasNews": false }
                """.formatted(revision), JsonCompareMode.STRICT));
        requests.asGameMaster(get(STATUS, campaign.getId())).andExpect(jsonPath("$.role").value("GM"));
    }

    @Test
    void aChangeToSomethingHiddenLeavesThePlayersRevision() throws Exception {
        JournalPage harbor = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
        JournalPage secret = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        fixture.part(harbor, JournalAudienceKind.ALL, null, "Ask [him](page:%s)".formatted(secret.getId()));
        JournalPart hidden = fixture.part(harbor, JournalAudienceKind.GM, "Hidden", "text");
        String forSam = revisionFor(sam);
        String forGameMaster = revisionFor(gameMaster);
        String startForSam = startFor(sam);

        entityManager.find(JournalPart.class, hidden.getId()).setBody("changed");
        assertThat(revisionFor(sam)).isEqualTo(forSam);
        assertThat(revisionFor(gameMaster)).isNotEqualTo(forGameMaster);

        entityManager.find(JournalPage.class, secret.getId()).setTitle("Changed");
        fixture.page(campaign, JournalPageKind.OTHER, "Another one");
        entityManager.remove(entityManager.find(JournalPart.class, hidden.getId()));
        JournalPart added = fixture.part(entityManager.find(JournalPage.class, harbor.getId()),
                JournalAudienceKind.GM, "Hidden", "text");
        added.setAudienceAt(LocalDateTime.now());
        entityManager.find(JournalPage.class, secret.getId()).setAudienceAt(LocalDateTime.now());
        assertThat(revisionFor(sam)).isEqualTo(forSam);
        assertThat(startFor(sam)).isEqualTo(startForSam).contains("\"news\":[]");
        requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));
    }

    @Test
    void aChangeToSomethingThePlayerSeesIsANewRevision() throws Exception {
        JournalPage harbor = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
        JournalPart part = fixture.part(harbor, JournalAudienceKind.GM, null, "text");
        String before = revisionFor(sam);

        entityManager.find(JournalPart.class, part.getId()).setAudience(JournalAudienceKind.ALL);

        assertThat(revisionFor(sam)).isNotEqualTo(before);
    }

    @Test
    void aNewNpcIsANewRevisionForTheGameMasterOnly() throws Exception {
        String forSam = revisionFor(sam);
        String forGameMaster = revisionFor(gameMaster);

        entityManager.find(Campaign.class, campaign.getId()).getNonPlayerCharacters()
                .add(fixture.sheet("Silas", entityManager.find(User.class, gameMaster.getId())));

        assertThat(revisionFor(gameMaster)).isNotEqualTo(forGameMaster);
        assertThat(revisionFor(sam)).isEqualTo(forSam);
    }

    @Test
    void whoPlaysAndWhetherTheCampaignEndedIsInTheGameMastersRevisionOnly() throws Exception {
        User kim = fixture.person("status-kim", Role.USER);
        String forSam = revisionFor(sam);
        List<String> forGameMaster = new ArrayList<>(List.of(revisionFor(gameMaster)));

        for (int i = 0; i < 2; i++) {
            String invite = JsonPath.read(
                    body(requests.asGameMaster(post(CAMPAIGN + "/invites", campaign.getId()))), "$.token");
            requests.as(kim, post("/api/dh/campaigns/join/{token}", invite)).andExpect(status().isOk());
            forGameMaster.add(revisionFor(gameMaster));
            assertThat(revisionFor(sam)).isEqualTo(forSam);

            requests.as(i == 0 ? kim : gameMaster, i == 0
                    ? post(CAMPAIGN + "/leave", campaign.getId())
                    : delete(CAMPAIGN + "/players/{userId}", campaign.getId(), kim.getId()))
                    .andExpect(status().is2xxSuccessful());
            forGameMaster.add(revisionFor(gameMaster));
            assertThat(revisionFor(sam)).isEqualTo(forSam);
        }
        requests.asGameMaster(post(CAMPAIGN + "/end", campaign.getId())).andExpect(status().is2xxSuccessful());
        forGameMaster.add(revisionFor(gameMaster));

        String withoutKim = forGameMaster.get(0);
        String withKim = forGameMaster.get(1);
        String ended = forGameMaster.get(5);
        assertThat(forGameMaster).containsExactly(withoutKim, withKim, withoutKim, withKim, withoutKim, ended);
        assertThat(List.of(withoutKim, withKim, ended)).doesNotHaveDuplicates();
        assertThat(revisionFor(sam)).isEqualTo(forSam);
    }

    // ==================== news and seen ====================

    @Test
    void aPageIsNewUntilItIsOpened() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        silas.setAudienceAt(LocalDateTime.now());

        requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(true));
        requests.asGameMaster(get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));
        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.pages[0].isNew").value(true))
                .andExpect(jsonPath("$.news.length()").value(1))
                .andExpect(jsonPath("$.news[0].partId").doesNotExist())
                .andExpect(content().json("""
                        { "news": [ { "pageId": "%s", "kind": "PERSON", "title": "Silas", "forYou": false } ] }
                        """.formatted(silas.getId())));

        requests.as(sam, put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());
        LocalDateTime first = seen().getFirst().getSeenAt();
        requests.as(sam, put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());

        assertThat(seen()).singleElement().satisfies(mark -> assertThat(mark.getSeenAt()).isAfter(first));
        requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));
        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.pages[0].isNew").doesNotExist())
                .andExpect(jsonPath("$.news").isEmpty());
    }

    @Test
    void aPartGivenLaterIsNew() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        JournalPart debt = fixture.partFor(silas, "A debt", "text", sam);
        fixture.persist(new JournalSeen(sam, silas, LocalDateTime.now().minusDays(2)));
        giveAt(LocalDateTime.now().minusDays(1));

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.pages[0].isNew").value(true))
                .andExpect(content().json("""
                        { "news": [ { "pageId": "%s", "partId": "%s", "kind": "PERSON", "title": "Silas",
                                      "heading": "A debt", "forYou": true } ] }
                        """.formatted(silas.getId(), debt.getId())));
    }

    /** From everyone to Sam and back to everyone: the grant keeps the time from before. */
    @Test
    void whatThePlayerHadAllAlongIsNeverNewAgain() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        JournalPart debt = fixture.part(silas, JournalAudienceKind.ALL, "A debt", "text");
        requests.as(sam, put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());

        JournalPart narrowed = entityManager.find(JournalPart.class, debt.getId());
        LocalDateTime givenAt = narrowed.getAudienceAt();
        narrowed.setAudience(JournalAudienceKind.SOME);
        narrowed.setAudienceAt(LocalDateTime.now().plusSeconds(1));
        fixture.grant(narrowed, entityManager.find(User.class, sam.getId()));
        giveAt(givenAt);
        requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));

        JournalPart widened = entityManager.find(JournalPart.class, debt.getId());
        widened.setAudience(JournalAudienceKind.ALL);
        widened.setAudienceAt(LocalDateTime.now().plusSeconds(1));
        requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));
    }

    /** Narrowed to Sam, widened again, and cut in two: the text was there before. */
    @Test
    void savingAPageDoesNotMakeOldTextNew() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        JournalPart debt = fixture.part(silas, JournalAudienceKind.ALL, null, "One. Two.");
        requests.as(sam, put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());
        String part = "{ \"id\": \"%s\", \"text\": \"One.\"%s }";

        List<String> saves = List.of(
                part.formatted(debt.getId(), ", \"audience\": { \"kind\": \"SOME\", \"userIds\": [%d] }".formatted(sam.getId())),
                part.formatted(debt.getId(), ", \"audience\": { \"kind\": \"ALL\" }"),
                part.formatted(debt.getId(), "") + ", { \"text\": \"Two.\", \"likePart\": \"%s\" }".formatted(debt.getId()));
        for (String parts : saves) {
            int version = entityManager.find(JournalPage.class, silas.getId()).getVersion();
            requests.asGameMaster(put(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), silas.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{ \"version\": %d, \"kind\": \"PERSON\", \"title\": \"Silas\", \"parts\": [%s] }"
                            .formatted(version, parts))).andExpect(status().isOk());

            requests.as(sam, get(STATUS, campaign.getId())).andExpect(jsonPath("$.hasNews").value(false));
        }
    }

    @Test
    void theStartNamesTheThreeLatestNews() throws Exception {
        for (int i = 1; i <= 4; i++) {
            fixture.openPage(campaign, JournalPageKind.OTHER, "Page " + i)
                    .setAudienceAt(LocalDateTime.now().minusDays(i));
        }

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(content().json("""
                        { "news": [ { "title": "Page 1" }, { "title": "Page 2" }, { "title": "Page 3" } ] }
                        """))
                .andExpect(jsonPath("$.news.length()").value(3))
                .andExpect(jsonPath("$.pages[3].isNew").value(true));
    }

    /** The others have the page as well, but nothing tells them that Sam has more of it. */
    @Test
    void whatOnlySamHasComesFirstForSamAndLeavesTheOthersNewsAsItWas() throws Exception {
        User kim = fixture.person("status-kim", Role.USER);
        entityManager.find(Campaign.class, campaign.getId()).getPlayers().add(kim);
        for (int i = 1; i <= 4; i++) {
            fixture.openPage(campaign, JournalPageKind.OTHER, "Page " + i)
                    .setAudienceAt(LocalDateTime.now().minusDays(i));
        }
        String startForKim = startFor(kim);
        String revisionForKim = revisionFor(kim);
        assertThat(startFor(sam)).isEqualTo(startForKim);

        fixture.partFor(pageNamed("Page 4"), "A debt", "text", entityManager.find(User.class, sam.getId()));
        fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", entityManager.find(User.class, sam.getId()));
        giveAt(LocalDateTime.now().minusDays(5));

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(content().json("""
                        { "news": [ { "title": "Page 4", "forYou": true }, { "title": "Silas", "forYou": true },
                                    { "title": "Page 1", "forYou": false } ] }
                        """))
                .andExpect(jsonPath("$.news.length()").value(3))
                .andExpect(jsonPath("$.news[0].heading").doesNotExist())
                .andExpect(jsonPath("$.pages[?(@.forYou == true)].title", contains("Page 4", "Silas")));
        assertThat(startFor(kim)).isEqualTo(startForKim).doesNotContain("\"forYou\":true");
        assertThat(revisionFor(kim)).isEqualTo(revisionForKim);
    }

    /** The list speaks of the whole page, the news only of what is new. */
    @Test
    void aPrivatePartThatWasReadIsMarkedInTheListAndNotInTheNews() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        fixture.partFor(silas, "A debt", "text", sam);
        fixture.persist(new JournalSeen(sam, silas, LocalDateTime.now().minusDays(2)));
        fixture.part(silas, JournalAudienceKind.ALL, "The inn", "text").setAudienceAt(LocalDateTime.now().minusDays(1));

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.pages[0].forYou").value(true))
                .andExpect(jsonPath("$.news[0].heading").value("The inn"))
                .andExpect(jsonPath("$.news[0].forYou").value(false));
    }

    @Test
    void aLineOrAPinForSomeMarksItsPageInTheListOfThoseWhoHaveIt() throws Exception {
        User kim = fixture.person("status-kim", Role.USER);
        entityManager.find(Campaign.class, campaign.getId()).getPlayers().add(kim);
        JournalPage session = session("Tonight", 8, JournalAudienceKind.ALL);
        JournalPage map = fixture.openPage(campaign, JournalPageKind.MAP, "Harbor");
        String startForKim = startFor(kim);

        asLine(fixture.partFor(entityManager.find(JournalPage.class, session.getId()), null, "text",
                entityManager.find(User.class, sam.getId())));
        fixture.pinFor(entityManager.find(JournalPage.class, map.getId()), "The inn", null,
                entityManager.find(User.class, sam.getId()));

        requests.as(sam, get(JOURNAL, campaign.getId())).andExpect(jsonPath("$.pages[*].forYou", contains(true, true)));
        requests.as(kim, get(JOURNAL, campaign.getId())).andExpect(jsonPath("$.pages[*].forYou", contains(false, false)));
        assertThat(startFor(kim)).isEqualTo(startForKim);
    }

    @Test
    void aGameMasterWhoOpensAPageLeavesNoMark() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");

        requests.asGameMaster(put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());

        assertThat(seen()).isEmpty();
    }

    @Test
    void aPageThePlayerCannotSeeCannotBeMarked() throws Exception {
        JournalPage hidden = fixture.page(campaign, JournalPageKind.PERSON, "Silas");

        for (String pageId : List.of(hidden.getId(), UNKNOWN_ID)) {
            requests.as(sam, put(SEEN, campaign.getId(), pageId))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("Not found"));
        }
        assertThat(seen()).isEmpty();
    }

    @Test
    void inAnEndedCampaignPagesCanStillBeOpened() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        campaign.endCampaign();

        requests.as(sam, put(SEEN, campaign.getId(), silas.getId())).andExpect(status().isNoContent());
        requests.as(sam, get(STATUS, campaign.getId())).andExpect(status().isOk());
    }

    @Test
    void aMarkGoesWithItsPage() {
        JournalPage first = fixture.openPage(campaign, JournalPageKind.OTHER, "One");
        JournalPage second = fixture.openPage(campaign, JournalPageKind.OTHER, "Two");
        fixture.persist(new JournalSeen(sam, first, LocalDateTime.now()));
        fixture.persist(new JournalSeen(sam, second, LocalDateTime.now()));
        fixture.done();

        entityManager.createQuery("DELETE FROM JournalPage p WHERE p.id = :id")
                .setParameter("id", first.getId()).executeUpdate();

        assertThat(seen()).singleElement().extracting(mark -> mark.getPage().getId()).isEqualTo(second.getId());
    }

    // ==================== the last session ====================

    @Test
    void theLastSessionIsTheLatestThePlayerSees() throws Exception {
        session("Hidden", 8, JournalAudienceKind.GM);
        JournalPage flood = session("The flood", 7, JournalAudienceKind.ALL);
        flood.setSessionDate(LocalDate.of(2026, 12, 20));
        session("The inn", 6, JournalAudienceKind.ALL);
        fixture.part(flood, JournalAudienceKind.GM, null, "Hidden");
        fixture.part(flood, JournalAudienceKind.ALL, null, "![map](picture:p4)");
        fixture.part(flood, JournalAudienceKind.ALL, null, "**Maren** is free. " + "And more. ".repeat(20));

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.lastTime.id").value(flood.getId()))
                .andExpect(jsonPath("$.lastTime.title").value("The flood"))
                .andExpect(jsonPath("$.lastTime.session.number").value(7))
                .andExpect(jsonPath("$.lastTime.session.date").value("2026-12-20"))
                .andExpect(jsonPath("$.lastTime.excerpt")
                        .value(allOf(startsWith("Maren is free. And more."), endsWith("…"))));
    }

    @Test
    void theRunningSessionIsNotTheLastOne() throws Exception {
        JournalPage running = session("Tonight", 8, JournalAudienceKind.ALL);
        JournalPage flood = session("The flood", 7, JournalAudienceKind.ALL);
        asLine(fixture.part(flood, JournalAudienceKind.ALL, null, "Maren is *free*"));
        fixture.state(campaign, running, null, null);

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.pages[0].session.running").value(true))
                .andExpect(jsonPath("$.lastTime.id").value(flood.getId()))
                .andExpect(jsonPath("$.lastTime.excerpt").value("Maren is free"));
    }

    @Test
    void theLineUnderTheTitleStandsForTheSession() throws Exception {
        JournalPage flood = session("The flood", 7, JournalAudienceKind.ALL);
        flood.setSummary("Maren is free");
        fixture.part(flood, JournalAudienceKind.ALL, null, "Something else");

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.lastTime.excerpt").value("Maren is free"));
    }

    // ==================== search ====================

    @Test
    void aSearchFindsWhatTheReaderSees() throws Exception {
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        JournalPart debt = fixture.part(silas, JournalAudienceKind.ALL, "A debt", "He owes **Pell** money");
        User kim = fixture.person("status-kim", Role.USER);
        JournalPart hidden = fixture.partFor(silas, null, "He is a traitor", kim);

        requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", "pell"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [ { "pageId": "%s", "partId": "%s", "kind": "PERSON", "title": "Silas",
                            "snippet": "A debt: He owes Pell money", "forYou": false } ]
                        """.formatted(silas.getId(), debt.getId()), JsonCompareMode.STRICT));
        requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", "traitor"))
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
        requests.asGameMaster(get(JOURNAL + "/gm/search", campaign.getId()).param("q", "traitor"))
                .andExpect(content().json("""
                        [ { "pageId": "%s", "partId": "%s", "kind": "PERSON", "title": "Silas",
                            "snippet": "He is a traitor", "audience": { "kind": "SOME", "userIds": [%d] } } ]
                        """.formatted(silas.getId(), hidden.getId(), kim.getId()), JsonCompareMode.STRICT));
    }

    @Test
    void aGameMastersHitSaysWhoThePageIsForIfTheWordsStandInNoPart() throws Exception {
        JournalPage silas = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        silas.setSummary("Runs the inn");

        requests.asGameMaster(get(JOURNAL + "/gm/search", campaign.getId()).param("q", "inn"))
                .andExpect(content().json("""
                        [ { "pageId": "%s", "kind": "PERSON", "title": "Silas", "snippet": "Runs the inn",
                            "audience": { "kind": "GM" } } ]
                        """.formatted(silas.getId()), JsonCompareMode.STRICT));
    }

    @Test
    void aSearchFindsLines() throws Exception {
        JournalPage session = session("Tonight", 8, JournalAudienceKind.ALL);
        String line = asLine(fixture.part(session, JournalAudienceKind.ALL, null, "The bell rings")).getId();
        String hidden = asLine(fixture.part(session, JournalAudienceKind.GM, null, "A second bell")).getId();

        requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", "bell"))
                .andExpect(jsonPath("$[*].partId", contains(line)));
        requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", "second"))
                .andExpect(jsonPath("$").isEmpty());
        requests.asGameMaster(get(JOURNAL + "/gm/search", campaign.getId()).param("q", "second"))
                .andExpect(jsonPath("$[0].partId").value(hidden))
                .andExpect(jsonPath("$[0].audience.kind").value("GM"));
    }

    @Test
    void aHitSaysWhetherThePageOrTheFoundThingIsForSome() throws Exception {
        User kim = fixture.person("status-kim", Role.USER);
        campaign.getPlayers().add(kim);
        JournalPage silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        fixture.part(silas, JournalAudienceKind.ALL, null, "Runs the inn");
        fixture.partFor(silas, null, "Owes money", sam);
        fixture.pinFor(fixture.openPage(campaign, JournalPageKind.MAP, "Harbor"), "The cellar", null, sam);
        asLine(fixture.partFor(session("Tonight", 8, JournalAudienceKind.ALL), null, "A bell rings", sam));
        fixture.part(fixture.pageFor(campaign, JournalPageKind.OTHER, "A letter", sam), JournalAudienceKind.ALL, null, "Signed");

        for (String forEveryone : List.of("silas", "runs")) {
            for (User player : List.of(sam, kim)) {
                requests.as(player, get(JOURNAL + "/search", campaign.getId()).param("q", forEveryone))
                        .andExpect(jsonPath("$[*].forYou", contains(false)));
            }
        }
        for (String forSam : List.of("owes", "cellar", "bell", "signed", "letter")) {
            requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", forSam))
                    .andExpect(jsonPath("$[*].forYou", contains(true)));
            requests.as(kim, get(JOURNAL + "/search", campaign.getId()).param("q", forSam))
                    .andExpect(content().json("[]", JsonCompareMode.STRICT));
        }
    }

    @Test
    void aSearchNeedsAFewLetters() throws Exception {
        for (String query : new String[] {"a", "a".repeat(101)}) {
            requests.as(sam, get(JOURNAL + "/search", campaign.getId()).param("q", query))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.q").exists());
        }
        requests.as(sam, get(JOURNAL + "/search", campaign.getId())).andExpect(status().isBadRequest());
    }

    @Test
    void aPlayerCannotSearchLikeAGameMaster() throws Exception {
        requests.as(sam, get(JOURNAL + "/gm/search", campaign.getId()).param("q", "a"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Not found"));
    }

    @Test
    void withoutSigningInThereIsNothing() throws Exception {
        fixture.done();
        for (MockHttpServletRequestBuilder request : List.of(
                get(STATUS, campaign.getId()),
                put(SEEN, campaign.getId(), UNKNOWN_ID),
                get(JOURNAL + "/search", campaign.getId()).param("q", "silas"),
                get(JOURNAL + "/gm/search", campaign.getId()).param("q", "silas"))) {
            mockMvc.perform(request).andExpect(status().isUnauthorized());
        }
    }

    // ==================== helpers ====================

    private JournalPage session(String title, int number, JournalAudienceKind audience) {
        JournalPage page = fixture.page(campaign, JournalPageKind.SESSION, title);
        page.setSessionNumber(number);
        page.setAudience(audience);
        return page;
    }

    private JournalPage pageNamed(String title) {
        return entityManager.createQuery("SELECT p FROM JournalPage p WHERE p.title = :title", JournalPage.class)
                .setParameter("title", title).getSingleResult();
    }

    /** Moves the time of every grant. */
    private void giveAt(LocalDateTime time) {
        entityManager.createQuery("UPDATE JournalGrant g SET g.grantedAt = :time")
                .setParameter("time", time).executeUpdate();
    }

    /** The revision in the status, which has to be the one at the start of the person's journal. */
    private String revisionFor(User person) throws Exception {
        String revision = JsonPath.read(body(requests.as(person, get(STATUS, campaign.getId()))), "$.revision");
        requests.as(person, get(person == gameMaster ? JOURNAL + "/gm" : JOURNAL, campaign.getId()))
                .andExpect(jsonPath("$.revision").value(revision));
        return revision;
    }

    private String startFor(User person) throws Exception {
        return body(requests.as(person, get(JOURNAL, campaign.getId())));
    }

    private List<JournalSeen> seen() {
        fixture.done();
        return entityManager.createQuery("SELECT s FROM JournalSeen s", JournalSeen.class).getResultList();
    }
}
