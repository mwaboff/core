package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalRequests.asJson;
import static com.aboff.core.service.dh.journal.JournalRequests.succeed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the table, where all players see the same, and for sharing the Fear.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class JournalTableIntegrationTest {

    private static final String CAMPAIGN = "/api/dh/campaigns/{campaignId}";
    private static final String JOURNAL = CAMPAIGN + "/journal";
    private static final String TABLE = JOURNAL + "/table";
    private static final String GM_TABLE = JOURNAL + "/gm/table";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    private JournalFixture fixture;
    private JournalRequests requests;
    private User gameMaster;
    private User sam;
    private User kim;
    private Campaign campaign;
    private JournalPage harbor;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("table-gm", Role.USER);
        sam = fixture.person("table-sam", Role.USER);
        kim = fixture.person("table-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
        requests = new JournalRequests(mockMvc, fixture, campaign, gameMaster);
        campaign.setFear(7);
        harbor = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
    }

    // ==================== showing ====================

    @Test
    void anEmptyTableHasNothingButAList() throws Exception {
        requests.as(sam, get(TABLE, campaign.getId())).andExpect(status().isOk())
                .andExpect(content().json("{ \"lines\": [], \"pictures\": [] }", JsonCompareMode.STRICT));
    }

    @Test
    void everyoneSeesTheSameOnTheTable() throws Exception {
        JournalPart open = fixture.part(harbor, JournalAudienceKind.ALL, "Ships", "Three of them");
        fixture.partFor(harbor, "For Sam", "One is stolen", sam);
        fixture.part(harbor, JournalAudienceKind.GM, "Hidden", "All are stolen");

        String shown = succeed(show(harbor, false));

        assertThat(JsonPath.<List<?>>read(shown, "$.change.now")).isEmpty();
        String since = JsonPath.read(shown, "$.table.since");
        for (User player : List.of(sam, kim)) {
            requests.as(player, get(TABLE, campaign.getId())).andExpect(content().json("""
                    { "page": { "id": "%s", "kind": "PLACE", "title": "Harbor", "forYou": false,
                                "parts": [ { "id": "%s", "heading": "Ships", "text": "Three of them", "forYou": false } ],
                                "lines": [], "pins": [], "pictures": [] },
                      "lines": [], "pictures": [] }
                    """.formatted(harbor.getId(), open.getId()), JsonCompareMode.STRICT));
            for (String address : List.of(JOURNAL, JOURNAL + "/status")) {
                requests.as(player, get(address, campaign.getId()))
                        .andExpect(jsonPath("$.table.pageId").value(harbor.getId()))
                        .andExpect(jsonPath("$.table.title").value("Harbor"))
                        .andExpect(jsonPath("$.table.kind").value("PLACE"))
                        .andExpect(jsonPath("$.table.since").value(since));
            }
        }
        requests.asGameMaster(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table.since").value(since));
    }

    @Test
    void aPageThatNotEveryoneHasIsOnlyShownIfItIsShared() throws Exception {
        JournalPage forSam = fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", sam);

        show(forSam, false).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Edit Conflict"));
        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page").doesNotExist());

        show(forSam, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.table.title").value("Silas"))
                .andExpect(jsonPath("$.change.now[0].audience.kind").value("ALL"))
                .andExpect(jsonPath("$.change.before[0].audience.userIds", contains(sam.getId().intValue())));
        requests.as(kim, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Silas"));
    }

    /** Hidden on this screen, and given to Sam on another one. */
    @Test
    void aPageWithOtherReadersIsNeitherSharedNorShown() throws Exception {
        JournalPage silas = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        succeed(requests.giveTo(JournalItemType.PAGE, silas.getId(),
                "{ \"kind\": \"SOME\", \"userIds\": [%d] }".formatted(sam.getId())));

        showFor("GM", silas).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Readers Changed"));
        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page").doesNotExist());
        requests.as(kim, get(JOURNAL + "/pages/{pageId}", campaign.getId(), silas.getId()))
                .andExpect(status().isNotFound());

        String readers = JsonPath.read(succeed(
                requests.asGameMaster(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), silas.getId()))), "$.readers");
        succeed(showFor(readers, silas));
        requests.as(kim, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Silas"));
        showFor(readers, silas).andExpect(status().isOk());
    }

    @Test
    void aPageThatIsNotAsSeenIsNeitherSharedNorShown() throws Exception {
        JournalPage silas = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        JournalPart plan = fixture.part(silas, JournalAudienceKind.GM, null, "Silas is a spy");
        Map<String, String> seen = requests.stampsOf(silas.getId());
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), "{ \"kind\": \"ALL\" }"));

        showAsSeen(seen, silas).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Edit Conflict"));
        requests.as(kim, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page").doesNotExist());
        requests.as(kim, get(JOURNAL + "/pages/{pageId}", campaign.getId(), silas.getId()))
                .andExpect(status().isNotFound());

        succeed(showAsSeen(requests.stampsOf(silas.getId()), silas));
        requests.as(kim, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Silas"));
        showAsSeen(seen, silas).andExpect(status().isOk());
    }

    @Test
    void undoingTheSharingEmptiesTheTable() throws Exception {
        JournalPage secret = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        String shown = succeed(show(secret, true));

        String change = shown.substring(shown.indexOf("\"change\":") + 9, shown.length() - 1);
        requests.asGameMaster(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change).andExpect(status().isOk());

        assertNothingIsShown();
        requests.as(sam, get(JOURNAL + "/pages/{pageId}", campaign.getId(), secret.getId()))
                .andExpect(status().isNotFound());
    }

    @Test
    void aPageThatIsTakenBackLeavesTheTableForGood() throws Exception {
        show(harbor, false);

        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(),
                "{ \"kind\": \"SOME\", \"userIds\": [%d] }".formatted(sam.getId())));
        assertNothingIsShown();

        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), "{ \"kind\": \"ALL\" }"));
        assertNothingIsShown();
    }

    @Test
    void takingBackAnotherPageLeavesTheTable() throws Exception {
        JournalPage inn = fixture.openPage(campaign, JournalPageKind.PLACE, "Inn");
        show(harbor, false);

        succeed(requests.giveTo(JournalItemType.PAGE, inn.getId(), "{ \"kind\": \"GM\" }"));

        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Harbor"));
    }

    @Test
    void aDeletedPageIsNotOnTheTable() throws Exception {
        show(harbor, false);

        requests.asGameMaster(delete(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), harbor.getId()))
                .andExpect(status().isNoContent());

        assertNothingIsShown();
    }

    @Test
    void showingTheSamePageAgainIsNewOnlyAfterItWasTakenAway() throws Exception {
        String since = JsonPath.read(succeed(show(harbor, false)), "$.table.since");
        String revision = revisionFor(sam);
        assertThat(JsonPath.<String>read(succeed(show(harbor, false)), "$.table.since")).isEqualTo(since);

        for (int i = 0; i < 2; i++) {
            requests.asGameMaster(delete(GM_TABLE, campaign.getId())).andExpect(status().isNoContent());
        }
        assertNothingIsShown();
        Thread.sleep(2);

        assertThat(JsonPath.<String>read(succeed(show(harbor, false)), "$.table.since")).isNotEqualTo(since);
        assertThat(revisionFor(sam)).isNotEqualTo(revision);
    }

    // ==================== the lines beside it ====================

    @Test
    void theLastThreeLinesForEveryoneAreOnTheTable() throws Exception {
        JournalPage session = fixture.openPage(campaign, JournalPageKind.SESSION, "Session 6");
        String older = fixture.picture(campaign, "Older").getId();
        String last = fixture.picture(campaign, "Last").getId();
        asLine(fixture.part(session, JournalAudienceKind.ALL, null, "![](picture:%s)".formatted(older)));
        for (int i = 1; i <= 4; i++) {
            asLine(fixture.part(session, JournalAudienceKind.ALL, null, "Line " + i));
            asLine(fixture.partFor(session, null, "For Sam " + i, sam));
            asLine(fixture.part(session, JournalAudienceKind.GM, null, "Hidden " + i));
        }
        asLine(fixture.part(session, JournalAudienceKind.ALL, null, "![](picture:%s)".formatted(last)));
        fixture.state(campaign, session, null, null);

        for (User player : List.of(sam, kim)) {
            requests.as(player, get(TABLE, campaign.getId()))
                    .andExpect(jsonPath("$.lines[*].text", contains("Line 3", "Line 4", "![](picture:%s)".formatted(last))))
                    .andExpect(jsonPath("$.pictures[*].id", contains(last)))
                    .andExpect(jsonPath("$.lines[*].forYou", contains(false, false, false)));
        }
    }

    @Test
    void theLinesOfASessionForSomeAreNotOnTheTable() throws Exception {
        JournalPage session = fixture.pageFor(campaign, JournalPageKind.SESSION, "Session 6", sam);
        asLine(fixture.part(session, JournalAudienceKind.ALL, null, "For whoever has the page"));
        fixture.state(campaign, session, null, null);

        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.lines").isEmpty());
    }

    // ==================== what a session remembers ====================

    @Test
    void aSessionRemembersWhatWasOnTheTable() throws Exception {
        JournalPage inn = fixture.openPage(campaign, JournalPageKind.PLACE, "Inn");
        JournalPage before = fixture.openPage(campaign, JournalPageKind.PLACE, "Before");
        show(before, false);
        show(harbor, false);
        String session = JsonPath.read(succeed(requests.asGameMaster(post(JOURNAL + "/gm/sessions", campaign.getId()),
                "{ \"number\": 6 }")), "$.id");
        show(inn, false);
        show(harbor, false);
        show(entityManager.find(JournalPage.class, session), true);
        requests.asGameMaster(delete(JOURNAL + "/gm/sessions/running", campaign.getId()));
        show(before, false);

        requests.asGameMaster(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session))
                .andExpect(jsonPath("$.shown[*].title", contains("Harbor", "Inn")));
        requests.as(sam, get(JOURNAL + "/pages/{pageId}", campaign.getId(), session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.shown").doesNotExist());

        requests.asGameMaster(delete(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), inn.getId()));
        requests.asGameMaster(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session))
                .andExpect(jsonPath("$.shown[*].title", contains("Harbor")));
    }

    // ==================== the end of a session ====================

    @Test
    void theEndOfASessionLeavesNothingOnTheTable(CapturedOutput output) throws Exception {
        succeed(requests.asGameMaster(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": true }"));
        startSession();
        succeed(show(harbor, false));

        endSession();

        assertNothingIsShown();
        requests.as(sam, get(JOURNAL + "/pages/{pageId}", campaign.getId(), harbor.getId())).andExpect(status().isOk());
        assertThat(fearSeenBySam()).containsOnly(7);
        assertThat(output.getOut()).containsOnlyOnce("journal table cleared");
    }

    @Test
    void aSessionEndsWithAnEmptyTableAsWell(CapturedOutput output) throws Exception {
        startSession();

        endSession();

        assertNothingIsShown();
        assertThat(output.getOut()).contains("journal session ended").doesNotContain("journal table cleared");
    }

    @Test
    void whatIsShownAfterASessionStays() throws Exception {
        String session = startSession();
        endSession();
        succeed(show(harbor, false));

        succeed(requests.asGameMaster(put(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session), """
                { "version": 0, "kind": "SESSION", "title": "Session 1", "summary": "A storm", "session": { "number": 1 },
                  "parts": [] }"""));
        endSession();

        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Harbor"));
    }

    @Test
    void aNewSessionLeavesTheTableAsItIs() throws Exception {
        succeed(show(harbor, false));

        startSession();
        startSession();

        requests.as(sam, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page.title").value("Harbor"));
    }

    // ==================== Fear ====================

    @Test
    void playersSeeTheFearWhileItIsShared() throws Exception {
        assertThat(fearSeenBySam()).containsOnlyNulls();
        String hidden = revisionFor(sam);
        requests.asGameMaster(patch(CAMPAIGN + "/fear", campaign.getId()), "{ \"fear\": 5 }")
                .andExpect(status().isOk());
        assertThat(revisionFor(sam)).isEqualTo(hidden);

        requests.asGameMaster(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": true }")
                .andExpect(status().isOk())
                .andExpect(content().json("{ \"value\": 5, \"max\": 12, \"shared\": true }", JsonCompareMode.STRICT));

        assertThat(fearSeenBySam()).containsOnly(5);
        requests.as(sam, get(TABLE, campaign.getId()))
                .andExpect(content().json(
                        "{ \"lines\": [], \"pictures\": [], \"fear\": { \"value\": 5, \"max\": 12 } }", JsonCompareMode.STRICT));
        String shared = revisionFor(sam);
        assertThat(shared).isNotEqualTo(hidden);
        requests.asGameMaster(patch(CAMPAIGN + "/fear", campaign.getId()), "{ \"fear\": 6 }");
        assertThat(revisionFor(sam)).isNotEqualTo(shared);

        requests.asGameMaster(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": false }")
                .andExpect(status().isOk());
        assertThat(fearSeenBySam()).containsOnlyNulls();
        assertThat(revisionFor(sam)).isEqualTo(hidden);
        requests.asGameMaster(get(CAMPAIGN, campaign.getId())).andExpect(jsonPath("$.fear").value(6));
        requests.asGameMaster(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.fear.value").value(6))
                .andExpect(jsonPath("$.fear.shared").value(false));
    }

    // ==================== who may ====================

    @Test
    void whatIsMissingOrUnknownIsRefused() throws Exception {
        requests.asGameMaster(put(GM_TABLE, campaign.getId()), "{ }").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.pageId").exists());
        requests.asGameMaster(put(GM_TABLE, campaign.getId()), "{ \"pageId\": \"zzzzzzzzzzzz\", \"share\": true }")
                .andExpect(status().isNotFound());
        requests.asGameMaster(put(JOURNAL + "/gm/fear", campaign.getId()), "{ }").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.shared").exists());
        requests.asGameMaster(get(TABLE, campaign.getId())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.as").exists());
    }

    @Test
    void inAnEndedCampaignTheTableIsEmpty() throws Exception {
        show(harbor, false);
        fixture.done();
        entityManager.find(Campaign.class, campaign.getId()).endCampaign();

        for (ResultActions refused : List.of(
                show(harbor, false),
                requests.asGameMaster(delete(GM_TABLE, campaign.getId())),
                requests.asGameMaster(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": true }"))) {
            refused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Invalid Operation"));
        }
        requests.as(sam, get(TABLE, campaign.getId())).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").doesNotExist());
        requests.as(sam, get(JOURNAL + "/status", campaign.getId())).andExpect(jsonPath("$.table").doesNotExist());
        requests.asGameMaster(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table").doesNotExist());
    }

    // ==================== helpers ====================

    private ResultActions show(JournalPage page, boolean share) throws Exception {
        return requests.asGameMaster(put(GM_TABLE, campaign.getId()), share
                ? "{ \"pageId\": \"%s\", \"share\": true }".formatted(page.getId())
                : "{ \"pageId\": \"%s\" }".formatted(page.getId()));
    }

    /** Shares and shows a page as an author who saw these readers. */
    private ResultActions showFor(String readers, JournalPage page) throws Exception {
        return requests.asGameMaster(put(GM_TABLE, campaign.getId()),
                "{ \"pageId\": \"%s\", \"share\": true, \"readers\": \"%s\" }".formatted(page.getId(), readers));
    }

    /** Shares and shows a page as an author who saw these stamps. */
    private ResultActions showAsSeen(Map<String, String> seen, JournalPage page) throws Exception {
        return requests.asGameMaster(put(GM_TABLE, campaign.getId()),
                "{ \"pageId\": \"%s\", \"share\": true, \"seen\": %s }".formatted(page.getId(), asJson(seen)));
    }

    private String startSession() throws Exception {
        return JsonPath.read(succeed(requests.asGameMaster(post(JOURNAL + "/gm/sessions", campaign.getId()), "{}")), "$.id");
    }

    private void endSession() throws Exception {
        succeed(requests.asGameMaster(delete(JOURNAL + "/gm/sessions/running", campaign.getId())));
    }

    private void assertNothingIsShown() throws Exception {
        for (User player : List.of(sam, kim)) {
            requests.as(player, get(TABLE, campaign.getId())).andExpect(jsonPath("$.page").doesNotExist());
            requests.as(player, get(JOURNAL + "/status", campaign.getId()))
                    .andExpect(jsonPath("$.table").doesNotExist());
        }
        requests.asGameMaster(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table").doesNotExist());
        fixture.done();
        assertThat(entityManager.find(JournalState.class, campaign.getId()).getShownPage()).isNull();
    }

    /** From every answer of a campaign that can have it. */
    private List<Integer> fearSeenBySam() throws Exception {
        String campaignAnswer = succeed(requests.as(sam, get(CAMPAIGN, campaign.getId())));
        String listAnswer = succeed(requests.as(sam, get("/api/dh/campaigns/mine")));
        String journalAnswer = succeed(requests.as(sam, get(JOURNAL, campaign.getId())));
        return Arrays.asList(
                JsonPath.<List<Integer>>read(campaignAnswer, "$..fear").stream().findFirst().orElse(null),
                JsonPath.<List<Integer>>read(listAnswer, "$..fear").stream().findFirst().orElse(null),
                JsonPath.<List<Integer>>read(journalAnswer, "$..fear.value").stream().findFirst().orElse(null));
    }

    private String revisionFor(User player) throws Exception {
        return JsonPath.read(succeed(requests.as(player, get(JOURNAL + "/status", campaign.getId()))), "$.revision");
    }
}
