package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalState;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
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
        campaign.setFear(7);
        harbor = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
    }

    // ==================== showing ====================

    @Test
    void anEmptyTableHasNothingButAList() throws Exception {
        read(get(TABLE, campaign.getId()), sam).andExpect(status().isOk())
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
            read(get(TABLE, campaign.getId()), player).andExpect(content().json("""
                    { "page": { "id": "%s", "kind": "PLACE", "title": "Harbor", "forYou": false,
                                "parts": [ { "id": "%s", "heading": "Ships", "text": "Three of them", "forYou": false } ],
                                "lines": [], "pins": [], "pictures": [] },
                      "lines": [], "pictures": [] }
                    """.formatted(harbor.getId(), open.getId()), JsonCompareMode.STRICT));
            for (String address : List.of(JOURNAL, JOURNAL + "/status")) {
                read(get(address, campaign.getId()), player).andExpect(jsonPath("$.table.pageId").value(harbor.getId()))
                        .andExpect(jsonPath("$.table.title").value("Harbor"))
                        .andExpect(jsonPath("$.table.kind").value("PLACE"))
                        .andExpect(jsonPath("$.table.since").value(since));
            }
        }
        send(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table.since").value(since));
    }

    @Test
    void aPageThatNotEveryoneHasIsOnlyShownIfItIsShared() throws Exception {
        JournalPage forSam = fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", sam);

        show(forSam, false).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Edit Conflict"));
        read(get(TABLE, campaign.getId()), sam).andExpect(jsonPath("$.page").doesNotExist());

        show(forSam, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.table.title").value("Silas"))
                .andExpect(jsonPath("$.change.now[0].audience.kind").value("ALL"))
                .andExpect(jsonPath("$.change.before[0].audience.userIds", contains(sam.getId().intValue())));
        read(get(TABLE, campaign.getId()), kim).andExpect(jsonPath("$.page.title").value("Silas"));
    }

    /** Hidden on this screen, and given to Sam on another one. */
    @Test
    void aPageWithOtherReadersIsNeitherSharedNorShown() throws Exception {
        JournalPage silas = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        share(silas, "{ \"kind\": \"SOME\", \"userIds\": [%d] }".formatted(sam.getId()));

        showFor("GM", silas).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Readers Changed"));
        read(get(TABLE, campaign.getId()), sam).andExpect(jsonPath("$.page").doesNotExist());
        read(get(JOURNAL + "/pages/{pageId}", campaign.getId(), silas.getId()), kim).andExpect(status().isNotFound());

        String readers = JsonPath.read(succeed(
                send(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), silas.getId()))), "$.readers");
        succeed(showFor(readers, silas));
        read(get(TABLE, campaign.getId()), kim).andExpect(jsonPath("$.page.title").value("Silas"));
        showFor(readers, silas).andExpect(status().isOk());
    }

    @Test
    void undoingTheSharingEmptiesTheTable() throws Exception {
        JournalPage secret = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        String shown = succeed(show(secret, true));

        String change = shown.substring(shown.indexOf("\"change\":") + 9, shown.length() - 1);
        send(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change).andExpect(status().isOk());

        assertNothingIsShown();
        read(get(JOURNAL + "/pages/{pageId}", campaign.getId(), secret.getId()), sam).andExpect(status().isNotFound());
    }

    @Test
    void aPageThatIsTakenBackLeavesTheTableForGood() throws Exception {
        show(harbor, false);

        share(harbor, "{ \"kind\": \"SOME\", \"userIds\": [%d] }".formatted(sam.getId()));
        assertNothingIsShown();

        share(harbor, "{ \"kind\": \"ALL\" }");
        assertNothingIsShown();
    }

    @Test
    void takingBackAnotherPageLeavesTheTable() throws Exception {
        JournalPage inn = fixture.openPage(campaign, JournalPageKind.PLACE, "Inn");
        show(harbor, false);

        share(inn, "{ \"kind\": \"GM\" }");

        read(get(TABLE, campaign.getId()), sam).andExpect(jsonPath("$.page.title").value("Harbor"));
    }

    @Test
    void aDeletedPageIsNotOnTheTable() throws Exception {
        show(harbor, false);

        send(delete(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), harbor.getId()))
                .andExpect(status().isNoContent());

        assertNothingIsShown();
    }

    @Test
    void showingTheSamePageAgainIsNewOnlyAfterItWasTakenAway() throws Exception {
        String since = JsonPath.read(succeed(show(harbor, false)), "$.table.since");
        String revision = revisionFor(sam);
        assertThat(JsonPath.<String>read(succeed(show(harbor, false)), "$.table.since")).isEqualTo(since);

        for (int i = 0; i < 2; i++) {
            send(delete(GM_TABLE, campaign.getId())).andExpect(status().isNoContent());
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
            read(get(TABLE, campaign.getId()), player)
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

        read(get(TABLE, campaign.getId()), sam).andExpect(jsonPath("$.lines").isEmpty());
    }

    // ==================== what a session remembers ====================

    @Test
    void aSessionRemembersWhatWasOnTheTable() throws Exception {
        JournalPage inn = fixture.openPage(campaign, JournalPageKind.PLACE, "Inn");
        JournalPage before = fixture.openPage(campaign, JournalPageKind.PLACE, "Before");
        show(before, false);
        show(harbor, false);
        String session = JsonPath.read(succeed(send(
                post(JOURNAL + "/gm/sessions", campaign.getId()), "{ \"number\": 6 }")), "$.id");
        show(inn, false);
        show(harbor, false);
        show(entityManager.find(JournalPage.class, session), true);
        send(delete(JOURNAL + "/gm/sessions/running", campaign.getId()));
        show(before, false);

        send(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session))
                .andExpect(jsonPath("$.shown[*].title", contains("Harbor", "Inn")));
        read(get(JOURNAL + "/pages/{pageId}", campaign.getId(), session), sam)
                .andExpect(status().isOk()).andExpect(jsonPath("$.shown").doesNotExist());

        send(delete(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), inn.getId()));
        send(get(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session))
                .andExpect(jsonPath("$.shown[*].title", contains("Harbor")));
    }

    // ==================== Fear ====================

    @Test
    void playersSeeTheFearWhileItIsShared() throws Exception {
        assertThat(fearSeenBySam()).containsOnlyNulls();
        String hidden = revisionFor(sam);
        send(patch(CAMPAIGN + "/fear", campaign.getId()), "{ \"fear\": 5 }").andExpect(status().isOk());
        assertThat(revisionFor(sam)).isEqualTo(hidden);

        send(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": true }")
                .andExpect(status().isOk())
                .andExpect(content().json("{ \"value\": 5, \"max\": 12, \"shared\": true }", JsonCompareMode.STRICT));

        assertThat(fearSeenBySam()).containsOnly(5);
        read(get(TABLE, campaign.getId()), sam)
                .andExpect(content().json(
                        "{ \"lines\": [], \"pictures\": [], \"fear\": { \"value\": 5, \"max\": 12 } }", JsonCompareMode.STRICT));
        String shared = revisionFor(sam);
        assertThat(shared).isNotEqualTo(hidden);
        send(patch(CAMPAIGN + "/fear", campaign.getId()), "{ \"fear\": 6 }");
        assertThat(revisionFor(sam)).isNotEqualTo(shared);

        send(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": false }").andExpect(status().isOk());
        assertThat(fearSeenBySam()).containsOnlyNulls();
        assertThat(revisionFor(sam)).isEqualTo(hidden);
        send(get(CAMPAIGN, campaign.getId())).andExpect(jsonPath("$.fear").value(6));
        send(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.fear.value").value(6))
                .andExpect(jsonPath("$.fear.shared").value(false));
    }

    // ==================== who may ====================

    @Test
    void whatIsMissingOrUnknownIsRefused() throws Exception {
        send(put(GM_TABLE, campaign.getId()), "{ }").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.pageId").exists());
        send(put(GM_TABLE, campaign.getId()), "{ \"pageId\": \"zzzzzzzzzzzz\", \"share\": true }")
                .andExpect(status().isNotFound());
        send(put(JOURNAL + "/gm/fear", campaign.getId()), "{ }").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.shared").exists());
        send(get(TABLE, campaign.getId())).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.as").exists());
    }

    @Test
    void inAnEndedCampaignTheTableIsEmpty() throws Exception {
        show(harbor, false);
        fixture.done();
        entityManager.find(Campaign.class, campaign.getId()).endCampaign();

        for (ResultActions refused : List.of(
                show(harbor, false),
                send(delete(GM_TABLE, campaign.getId())),
                send(put(JOURNAL + "/gm/fear", campaign.getId()), "{ \"shared\": true }"))) {
            refused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Invalid Operation"));
        }
        read(get(TABLE, campaign.getId()), sam).andExpect(status().isOk()).andExpect(jsonPath("$.page").doesNotExist());
        read(get(JOURNAL + "/status", campaign.getId()), sam).andExpect(jsonPath("$.table").doesNotExist());
        send(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table").doesNotExist());
    }

    // ==================== helpers ====================

    private ResultActions show(JournalPage page, boolean share) throws Exception {
        return send(put(GM_TABLE, campaign.getId()), share
                ? "{ \"pageId\": \"%s\", \"share\": true }".formatted(page.getId())
                : "{ \"pageId\": \"%s\" }".formatted(page.getId()));
    }

    /** Shares and shows a page as an author who saw these readers. */
    private ResultActions showFor(String readers, JournalPage page) throws Exception {
        return send(put(GM_TABLE, campaign.getId()),
                "{ \"pageId\": \"%s\", \"share\": true, \"readers\": \"%s\" }".formatted(page.getId(), readers));
    }

    private void share(JournalPage page, String audience) throws Exception {
        succeed(send(put(JOURNAL + "/gm/audience", campaign.getId()),
                "{ \"type\": \"PAGE\", \"id\": \"%s\", \"audience\": %s }".formatted(page.getId(), audience)));
    }

    private void assertNothingIsShown() throws Exception {
        for (User player : List.of(sam, kim)) {
            read(get(TABLE, campaign.getId()), player).andExpect(jsonPath("$.page").doesNotExist());
            read(get(JOURNAL + "/status", campaign.getId()), player).andExpect(jsonPath("$.table").doesNotExist());
        }
        send(get(JOURNAL + "/gm", campaign.getId())).andExpect(jsonPath("$.table").doesNotExist());
        fixture.done();
        assertThat(entityManager.find(JournalState.class, campaign.getId()).getShownPage()).isNull();
    }

    /** From every answer of a campaign that can have it. */
    private List<Integer> fearSeenBySam() throws Exception {
        String campaignAnswer = succeed(read(get(CAMPAIGN, campaign.getId()), sam));
        String listAnswer = succeed(read(get("/api/dh/campaigns/mine"), sam));
        String journalAnswer = succeed(read(get(JOURNAL, campaign.getId()), sam));
        return Arrays.asList(
                JsonPath.<List<Integer>>read(campaignAnswer, "$..fear").stream().findFirst().orElse(null),
                JsonPath.<List<Integer>>read(listAnswer, "$..fear").stream().findFirst().orElse(null),
                JsonPath.<List<Integer>>read(journalAnswer, "$..fear.value").stream().findFirst().orElse(null));
    }

    private String revisionFor(User player) throws Exception {
        return JsonPath.read(succeed(read(get(JOURNAL + "/status", campaign.getId()), player)), "$.revision");
    }

    private static String succeed(ResultActions result) throws Exception {
        return result.andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return read(request, gameMaster);
    }

    private ResultActions read(MockHttpServletRequestBuilder request, User person) throws Exception {
        fixture.done();
        return mockMvc.perform(request.with(signedInAs(person)));
    }
}
