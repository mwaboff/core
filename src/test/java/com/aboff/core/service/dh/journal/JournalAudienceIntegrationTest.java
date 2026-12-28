package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalRequests.stampsIn;
import static com.aboff.core.service.dh.journal.JournalRequests.succeed;
import static com.aboff.core.service.dh.journal.JournalRequests.withStampsIn;
import static com.aboff.core.service.dh.journal.JournalRequests.withoutStamps;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for changing who the things in a journal are for. What counts is what the
 * players can read afterwards. Which audiences opening a page leads to is in
 * {@link PageAudiencesTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalAudienceIntegrationTest {

    private static final String CAMPAIGN = "/api/dh/campaigns/{campaignId}";
    private static final String AUDIENCE = CAMPAIGN + "/journal/gm/audience";
    private static final String GM = "{ \"kind\": \"GM\" }";
    private static final String ALL = "{ \"kind\": \"ALL\" }";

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

    /** For Sam. The debt is for whoever has the page, the plan for nobody. */
    private JournalPage harbor;
    private JournalPart debt;
    private JournalPart plan;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("audience-gm", Role.USER);
        sam = fixture.person("audience-sam", Role.USER);
        kim = fixture.person("audience-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
        requests = new JournalRequests(mockMvc, fixture, campaign, gameMaster);
        harbor = fixture.pageFor(campaign, JournalPageKind.PLACE, "Harbor", sam);
        debt = fixture.part(harbor, JournalAudienceKind.ALL, "A debt", "Silas owes money");
        plan = fixture.part(harbor, JournalAudienceKind.GM, "A plan", "Silas wants to flee");
    }

    // ==================== PUT /gm/audience ====================

    @Test
    void aPageCanBeGivenToOneMorePlayer() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(kim, sam)));

        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
        assertThat(JsonPath.<String>read(change, "$.state")).isNotEmpty();
        assertThatJson(change, """
                { "now": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "SOME", "userIds": [%2$d, %3$d] } } ],
                  "before": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "SOME", "userIds": [%2$d] } } ] }
                """.formatted(harbor.getId(), sam.getId(), kim.getId()));
    }

    @Test
    void takingBackAPageClosesItAndLeavesItsParts() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), GM));

        assertThat(partsSeenBy(sam)).isNull();
        assertThat(JsonPath.<List<?>>read(change, "$.now")).hasSize(1);
        assertThat(entityManager.find(JournalPart.class, debt.getId()).getAudience()).isEqualTo(JournalAudienceKind.ALL);
    }

    @Test
    void aPartForOnePlayerIsSeenByThatPlayerOnly() throws Exception {
        harbor.setAudience(JournalAudienceKind.ALL);

        succeed(requests.giveTo(JournalItemType.PART, debt.getId(), only(kim)));

        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());
        assertThat(partsSeenBy(sam)).isEmpty();
    }

    @Test
    void aPartDoesNotOpenItsPageUnasked() throws Exception {
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), ALL));

        assertThat(partsSeenBy(sam)).containsExactly(debt.getId(), plan.getId());
        assertThat(partsSeenBy(kim)).isNull();
    }

    @Test
    void aPartThatOpensItsPageShowsNothingElseOfIt() throws Exception {
        JournalPart forKimOnce = fixture.partFor(harbor, null, "Kim must not read this again", kim);

        String change = succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));

        assertThat(partsSeenBy(kim)).containsExactly(plan.getId());
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId(), plan.getId());
        assertThatJson(change, """
                { "now": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "ALL" } },
                           { "type": "PART", "id": "%2$s", "audience": { "kind": "SOME", "userIds": [%5$d] } },
                           { "type": "PART", "id": "%3$s", "audience": { "kind": "ALL" } },
                           { "type": "PART", "id": "%4$s", "audience": { "kind": "GM" } } ],
                  "before": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "SOME", "userIds": [%5$d] } },
                              { "type": "PART", "id": "%2$s", "audience": { "kind": "ALL" } },
                              { "type": "PART", "id": "%3$s", "audience": { "kind": "GM" } },
                              { "type": "PART", "id": "%4$s", "audience": { "kind": "SOME", "userIds": [%6$d] } } ] }
                """.formatted(harbor.getId(), debt.getId(), plan.getId(), forKimOnce.getId(), sam.getId(), kim.getId()));
    }

    @Test
    void whoeverKeepsAPartKeepsTheDayTheyGotIt() throws Exception {
        LocalDateTime givenAt = debt.getAudienceAt();

        succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));

        assertThat(grantsOn(debt)).extracting(JournalGrant::getGrantedAt).containsExactly(givenAt);
    }

    @Test
    void someWithoutNamesIsForNobody() throws Exception {
        String change = succeed(requests.giveTo(
                JournalItemType.PAGE, harbor.getId(), "{ \"kind\": \"SOME\", \"userIds\": [] }"));

        assertThat(partsSeenBy(sam)).isNull();
        assertThat(JsonPath.<String>read(change, "$.now[0].audience.kind")).isEqualTo("GM");
    }

    @Test
    void askingForWhatIsThereChangesNothing() throws Exception {
        LocalDateTime audienceAt = harbor.getAudienceAt();

        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam)));

        assertThatJson(change, "{ \"now\": [], \"before\": [] }");
        assertThat(entityManager.find(JournalPage.class, harbor.getId()).getAudienceAt()).isEqualTo(audienceAt);
    }

    @Test
    void onlyPlayersCanBeNamed() throws Exception {
        User stranger = fixture.person("audience-stranger", Role.USER);
        for (User nobody : List.of(stranger, gameMaster)) {
            requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam, nobody))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors['audience.userIds']").exists());
        }
        assertThat(partsSeenBy(sam)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{ }",
            "{ \"type\": \"PART\", \"audience\": { \"kind\": \"ALL\" } }",
            "{ \"type\": \"PART\", \"id\": \"x\" }",
            "{ \"type\": \"PART\", \"id\": \"x\", \"audience\": { } }",
            "{ \"type\": \"PART\", \"id\": \"x\", \"audience\": { \"kind\": \"EVERYONE\" } }",
            "{ \"type\": \"PART\", \"id\": \"x\", \"audience\": { \"kind\": \"SOME\", \"userIds\": [null] } }",
            "{ \"type\": \"CHAPTER\", \"id\": \"x\", \"audience\": { \"kind\": \"ALL\" } }"
    })
    void anIncompleteRequestIsRefused(String body) throws Exception {
        requests.asGameMaster(put(AUDIENCE, campaign.getId()), body).andExpect(status().isBadRequest());
    }

    @Test
    void onlyThingsOfThisJournalCanBeChanged() throws Exception {
        Campaign elsewhere = fixture.campaign("Beta", gameMaster, sam);
        JournalPage foreign = fixture.page(elsewhere, JournalPageKind.OTHER, "Foreign");

        requests.giveTo(JournalItemType.PAGE, foreign.getId(), ALL).andExpect(status().isNotFound());
        requests.giveTo(JournalItemType.PAGE, "zzzzzzzzzzzz", ALL).andExpect(status().isNotFound());
        requests.giveTo(JournalItemType.PAGE, debt.getId(), ALL).andExpect(status().isNotFound());
        requests.giveTo(JournalItemType.PART, harbor.getId(), ALL).andExpect(status().isNotFound());
        assertThat(entityManager.find(JournalPage.class, foreign.getId()).getAudience())
                .isEqualTo(JournalAudienceKind.GM);
    }

    @Test
    void onlyThoseWhoRunTheCampaignChangeAnything() throws Exception {
        User admin = fixture.person("audience-admin", Role.ADMIN);
        String change = succeed(requests.giveTo(JournalItemType.PART, plan.getId(), ALL));
        String body = "{ \"type\": \"PAGE\", \"id\": \"%s\", \"audience\": %s }".formatted(harbor.getId(), ALL);
        for (User nobody : List.of(sam, kim, admin)) {
            requests.as(nobody, put(AUDIENCE, campaign.getId())
                    .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Not found"));
            requests.as(nobody, put(AUDIENCE + "/undo", campaign.getId())
                    .contentType(MediaType.APPLICATION_JSON).content(change))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Not found"));
        }
        assertThat(partsSeenBy(kim)).isNull();
        assertThat(partsSeenBy(sam)).contains(plan.getId());
    }

    @Test
    void nothingChangesInAnEndedCampaign() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), GM));
        entityManager.find(Campaign.class, campaign.getId()).endCampaign();

        requests.giveTo(JournalItemType.PAGE, harbor.getId(), ALL).andExpect(status().isBadRequest());
        undo(change).andExpect(status().isBadRequest());

        assertThat(partsSeenBy(sam)).isNull();
    }

    // ==================== what the author saw ====================

    @Test
    void nobodyGetsATextThatHasChangedSince() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        entityManager.find(JournalPart.class, plan.getId()).setBody("Silas is a spy");

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim)));
        assertThat(partsSeenBy(kim)).isNull();

        succeed(requests.giveAsSeen(requests.stampsOf(harbor.getId()), JournalItemType.PART, plan.getId(), only(kim)));
        assertThat(partsSeenBy(kim)).containsExactly(plan.getId());
    }

    /** The text is the same all the time. */
    @Test
    void nobodyGetsWhatWasHiddenSince() throws Exception {
        plan.setAudience(JournalAudienceKind.SOME);
        fixture.grant(plan, kim);
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), GM));

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim)));
        assertThat(partsSeenBy(kim)).isNull();
    }

    /** The page is given; what comes along is what the author saw as open on it, no more. */
    @Test
    void whoeverGetsAPageGetsOnlyWhatWasOpenOnIt() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), ALL));

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), ALL));
        assertThat(partsSeenBy(kim)).isNull();
    }

    @Test
    void whoeverGetsAPageGetsNothingThatWasAddedSince() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        fixture.part(entityManager.find(JournalPage.class, harbor.getId()), JournalAudienceKind.ALL, null, "New");

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), ALL));
    }

    @Test
    void aPageIsNotOpenedOnceItHasAnotherTitle() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        entityManager.find(JournalPage.class, harbor.getId()).setTitle("The smugglers’ harbor");

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PART, debt.getId(), only(kim)));
        assertThat(partsSeenBy(kim)).isNull();
    }

    /** "Like the page" on a page for Sam, which was given to everyone on another screen. */
    @Test
    void whoHasThePageHasToBeAsSeenForWhatIsGivenOnIt() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), ALL));

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), ALL));
        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());
    }

    /** Sam ran the campaign when the author saw the page. It was for Sam by name all the time. */
    @Test
    void whoIsAPlayerHasToBeAsSeenToo() throws Exception {
        succeed(requests.asGameMaster(post(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.asGameMaster(delete(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), ALL));
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    /** The same with a part for Sam on a page that is given. */
    @Test
    void whoIsAPlayerHasToBeAsSeenForWhatIsOnThePage() throws Exception {
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), GM));
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), only(sam)));
        succeed(requests.asGameMaster(post(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.asGameMaster(delete(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));

        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), ALL));
        assertThat(partsSeenBy(sam)).isNull();
    }

    @Test
    void whatIsNotGivenMayHaveChanged() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        JournalPage changed = entityManager.find(JournalPage.class, harbor.getId());
        entityManager.find(JournalPart.class, plan.getId()).setBody("Silas is a spy");
        fixture.part(changed, JournalAudienceKind.ALL, null, "New");
        asLine(fixture.part(changed, JournalAudienceKind.ALL, null, "A line"));
        fixture.pin(changed, JournalAudienceKind.ALL, "A pin", null);
        assertThat(requests.stampsOf(harbor.getId())).hasSize(6).doesNotContainEntry(plan.getId(), seen.get(plan.getId()));

        succeed(requests.giveAsSeen(seen, JournalItemType.PART, debt.getId(), only(sam, kim)));
        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());
    }

    @Test
    void takingAwayIsNeverRefusedForWhatHasChanged() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        entityManager.find(JournalPage.class, harbor.getId()).setTitle("The smugglers’ harbor");
        entityManager.find(JournalPart.class, debt.getId()).setBody("Silas owes a life");
        assertThat(requests.stampsOf(harbor.getId())).doesNotContainEntry(harbor.getId(), seen.get(harbor.getId()))
                .doesNotContainEntry(debt.getId(), seen.get(debt.getId()));

        succeed(requests.giveAsSeen(seen, JournalItemType.PART, debt.getId(), GM));
        succeed(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), GM));
        assertThat(partsSeenBy(sam)).isNull();
    }

    /** One step after the other, without loading the page in between. */
    @Test
    void eachChangeAnswersWithTheStampsForTheNext() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());

        seen = withStampsIn(succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim))), seen);
        assertThat(seen).isEqualTo(requests.stampsOf(harbor.getId()));
        seen = withStampsIn(succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), GM)), seen);
        String given = succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), ALL));
        seen = withStampsIn(given, seen);
        seen = withStampsIn(succeed(requests.asGameMaster(put(AUDIENCE + "/undo", campaign.getId()), given)), seen);
        seen = withStampsIn(succeed(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), ALL)), seen);
        succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), ALL));

        assertThat(partsSeenBy(kim)).containsExactly(plan.getId());
    }

    /** Hiding is never refused. Its answer must not pass for having seen the new text. */
    @Test
    void hidingDoesNotTellTheStampOfATextItsAuthorHasNotSeen() throws Exception {
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), only(sam)));
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        entityManager.find(JournalPart.class, plan.getId()).setBody("Silas is a spy");

        String hidden = succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), GM));

        assertChangedSince(requests.giveAsSeen(withStampsIn(hidden, seen), JournalItemType.PART, plan.getId(), ALL));
    }

    @Test
    void undoingDoesNotTellItEither() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        String given = succeed(requests.giveAsSeen(seen, JournalItemType.PART, debt.getId(), only(sam, kim)));
        entityManager.find(JournalPart.class, debt.getId()).setBody("Silas owes a life");

        String undone = succeed(requests.asGameMaster(put(AUDIENCE + "/undo", campaign.getId()), given));

        assertThat(partsSeenBy(kim)).isNull();
        assertThat(stampsIn(undone)).containsOnlyKeys(harbor.getId());
    }

    /** Repeated because its answer was lost. */
    @Test
    void theRepeatOfAChangeIsAcceptedWhateverItsAuthorSaw() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId());
        succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim)));

        assertThatJson(succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim))),
                "{ \"now\": [], \"before\": [] }");
    }

    @Test
    void onlyTheStampOfThePageMayBeMissing() throws Exception {
        Map<String, String> seen = new HashMap<>(requests.stampsOf(harbor.getId()));

        assertChangedSince(requests.giveAsSeen(Map.of(), JournalItemType.PART, plan.getId(), only(kim)));
        assertChangedSince(requests.giveAsSeen(Map.of(harbor.getId(), seen.get(harbor.getId())),
                JournalItemType.PART, plan.getId(), only(kim)));
        seen.remove(harbor.getId());
        succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(sam)));
        assertThat(partsSeenBy(sam)).contains(plan.getId());

        assertChangedSince(requests.giveAsSeen(requests.stampsOf(harbor.getId(), debt.getId()), JournalItemType.PART, debt.getId(), only(kim)));
        assertChangedSince(requests.giveAsSeen(seen, JournalItemType.PAGE, harbor.getId(), ALL));
        assertThat(partsSeenBy(kim)).isNull();
    }

    /** What was there before has none, because it is only for undoing. */
    @Test
    void aChangeHasStampsOfWhatItsAuthorSawAndOfNothingElse() throws Exception {
        Map<String, String> seen = requests.stampsOf(harbor.getId(), harbor.getId(), plan.getId());

        String change = succeed(requests.giveAsSeen(seen, JournalItemType.PART, plan.getId(), only(kim)));
        assertThat(JsonPath.<List<?>>read(change, "$.now")).as("with the debt, which was narrowed").hasSize(3);
        assertThat(stampsIn(change)).containsOnlyKeys(harbor.getId(), plan.getId());
        assertThat(JsonPath.<List<?>>read(change, "$.before[?(@.stamp)]")).isEmpty();

        assertThat(stampsIn(succeed(requests.giveTo(JournalItemType.PART, plan.getId(), GM)))).as("nothing was said").isEmpty();
    }

    private static void assertChangedSince(ResultActions answer) throws Exception {
        answer.andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Edit Conflict"));
    }

    // ==================== the readers the author saw ====================

    /** "Like the page" on a hidden page, which was given to everyone on another screen. */
    @Test
    void aChangeForOtherReadersIsRefused() throws Exception {
        String seen = readersOfHarbor();
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), ALL));

        changeFor(seen, "PART", plan.getId(), ALL)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Readers Changed"));
        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());

        succeed(changeFor(readersOfHarbor(), "PART", plan.getId(), ALL));
        assertThat(partsSeenBy(kim)).containsExactly(debt.getId(), plan.getId());
    }

    @Test
    void aChangeSaysWhoTheReadersAreNow() throws Exception {
        String before = readersOfHarbor();

        String given = JsonPath.read(succeed(changeFor(before, "PART", plan.getId(), ALL)), "$.readers");
        assertThat(given).isEqualTo(readersOfHarbor()).isNotEqualTo(before);

        String takenBack = JsonPath.read(succeed(changeFor(given, "PART", plan.getId(), GM)), "$.readers");
        assertThat(takenBack).isEqualTo(before);
    }

    @Test
    void theRepeatOfAChangeIsAcceptedWhoeverReadsThePage() throws Exception {
        String seen = readersOfHarbor();
        succeed(changeFor(seen, "PART", plan.getId(), ALL));

        String repeated = succeed(changeFor(seen, "PART", plan.getId(), ALL));

        assertThatJson(repeated, "{ \"now\": [], \"before\": [] }");
        assertThat(JsonPath.<String>read(repeated, "$.readers")).isEqualTo(readersOfHarbor());
    }

    /** The page stays for Sam by name, as before, so only the readers tell of it. */
    @Test
    void aPlayerWhoRunsTheCampaignForAWhileIsNoReader() throws Exception {
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam)));
        String readBySam = readersOfHarbor();

        succeed(requests.asGameMaster(post(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));
        assertThat(readersOfHarbor()).isEqualTo("GM");
        String change = succeed(changeFor("GM", "PART", plan.getId(), ALL));
        assertThat(JsonPath.<String>read(change, "$.readers")).isEqualTo("GM");
        succeed(requests.giveTo(JournalItemType.PART, plan.getId(), GM));
        succeed(requests.asGameMaster(delete(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));

        assertThat(readersOfHarbor()).isEqualTo(readBySam);
        changeFor("GM", "PART", plan.getId(), ALL)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Readers Changed"));
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    // ==================== PUT /gm/audience/undo ====================

    @Test
    void undoingRestoresEveryAudience() throws Exception {
        JournalPart forKimOnce = fixture.partFor(harbor, null, "Kim must not read this again", kim);
        String change = succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));

        String undone = succeed(undo(change));

        assertThat(partsSeenBy(kim)).isNull();
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
        assertThat(grantsOn(forKimOnce)).extracting(grant -> grant.getUser().getId()).containsExactly(kim.getId());
        assertThat(JsonPath.<Object>read(withoutStamps(undone), "$.now")).isEqualTo(JsonPath.read(change, "$.before"));
        assertThat(JsonPath.<Object>read(undone, "$.before")).isEqualTo(JsonPath.read(withoutStamps(change), "$.now"));
    }

    @Test
    void undoingCanBeUndone() throws Exception {
        String undone = succeed(undo(succeed(requests.openWith(JournalItemType.PART, plan.getId(), only(kim)))));

        succeed(undo(undone));

        assertThat(partsSeenBy(kim)).containsExactly(plan.getId());
    }

    @Test
    void undoingGivesBackWhatWasTaken() throws Exception {
        succeed(undo(succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), GM))));

        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    @Test
    void twoChangesAreUndoneInReverseOrder() throws Exception {
        String first = succeed(requests.giveTo(JournalItemType.PART, debt.getId(), GM));
        String second = succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));

        succeed(undo(second));
        succeed(undo(first));

        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
        assertThat(partsSeenBy(kim)).isNull();
    }

    @Test
    void aSecondUndoOfTheSameChangeIsRefused() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PART, plan.getId(), ALL));
        succeed(undo(change));

        assertRefused(change);
    }

    @Test
    void undoingIsRefusedIfAnAudienceWasChangedSince() throws Exception {
        String change = succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));
        succeed(requests.giveTo(JournalItemType.PART, debt.getId(), GM));

        assertRefused(change);
        assertThat(partsSeenBy(sam)).containsExactly(plan.getId());
    }

    @Test
    void undoingDoesNotGiveAPartToThoseWhoGotThePageSince() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PART, debt.getId(), GM));
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), ALL));

        assertRefused(change);
        assertThat(partsSeenBy(kim)).isEmpty();
    }

    @Test
    void undoingDoesNotShowWhatWasWrittenSince() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PART, debt.getId(), GM));
        entityManager.find(JournalPart.class, debt.getId()).setBody("Silas is a traitor");

        assertRefused(change);
        assertThat(partsSeenBy(sam)).isEmpty();
    }

    @Test
    void undoingDoesNotShowAPartThatWasAddedSince() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(kim)));
        fixture.part(entityManager.find(JournalPage.class, harbor.getId()),
                JournalAudienceKind.ALL, null, "For Kim, who has the page");

        assertRefused(change);
        assertThat(partsSeenBy(sam)).isNull();
    }

    @Test
    void undoingNeedsTheStateOfThePageToShowSomething() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PART, debt.getId(), GM));

        assertRefused(change.replaceAll(",?\"state\":\"[^\"]*\"", ""));
    }

    @Test
    void undoingThatOnlyTakesBackDoesNotMindNewText() throws Exception {
        String change = succeed(requests.openWith(JournalItemType.PART, plan.getId(), ALL));
        entityManager.find(JournalPart.class, plan.getId()).setBody("The text has grown");

        succeed(undo(change));

        assertThat(partsSeenBy(kim)).isNull();
        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    @Test
    void undoingIsRefusedIfAPartIsGone() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PART, plan.getId(), ALL));
        entityManager.remove(entityManager.find(JournalPart.class, plan.getId()));

        assertRefused(change);
    }

    @Test
    void undoingIsRefusedForThingsOfAnotherJournal() throws Exception {
        Campaign elsewhere = fixture.campaign("Beta", gameMaster, sam);
        JournalPage foreign = fixture.page(elsewhere, JournalPageKind.OTHER, "Foreign");

        assertRefused("""
                { "now": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "GM" } } ],
                  "before": [ { "type": "PAGE", "id": "%1$s", "audience": { "kind": "ALL" } } ] }
                """.formatted(foreign.getId()));
    }

    @Test
    void undoingIsRefusedIfSomebodyItNamesHasLeft() throws Exception {
        String change = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), GM));
        succeed(requests.as(sam, post(CAMPAIGN + "/leave", campaign.getId())));

        assertRefused(change);
        assertThat(grantsOn(harbor)).isEmpty();
    }

    @Test
    void theTwoListsMustNameTheSameThings() throws Exception {
        String item = "{ \"type\": \"PART\", \"id\": \"%s\", \"audience\": { \"kind\": \"ALL\" } }";
        String debtItem = item.formatted(debt.getId());
        String planItem = item.formatted(plan.getId());

        undo("{ \"now\": [%s], \"before\": [%s, %s] }".formatted(debtItem, debtItem, planItem))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.before").exists());
        undo("{ \"now\": [%s], \"before\": [%s, %s] }".formatted(debtItem, debtItem, debtItem))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.before").exists());
        undo("{ \"now\": [%s] }".formatted(debtItem)).andExpect(status().isBadRequest());
        undo("{ \"now\": [null], \"before\": [] }").andExpect(status().isBadRequest());

        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    @Test
    void undoingNothingDoesNothing() throws Exception {
        String nothing = succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam)));

        assertThat(succeed(undo(nothing))).isEqualTo(nothing);
    }

    // ==================== Players who come and go ====================

    @Test
    void whoeverLeavesAndComesBackHasNothingLeft() throws Exception {
        fixture.partFor(harbor, null, "For Sam", sam);
        fixture.grant(fixture.openPage(campaign, JournalPageKind.OTHER, "For Sam, then for everyone"), sam);
        succeed(requests.as(sam, put(CAMPAIGN + "/journal/pages/{pageId}/seen", campaign.getId(), harbor.getId())));

        succeed(requests.as(sam, post(CAMPAIGN + "/leave", campaign.getId())));
        succeed(requests.asGameMaster(post(CAMPAIGN + "/players/{userId}", campaign.getId(), sam.getId())));

        assertThat(partsSeenBy(sam)).isNull();
        assertThat(grantsOf(sam)).isEmpty();
        assertThat(entityManager.createQuery("SELECT s FROM JournalSeen s").getResultList()).isEmpty();
    }

    @Test
    void whoeverIsKickedAndComesBackHasNothingLeft() throws Exception {
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam, kim)));

        succeed(requests.asGameMaster(delete(CAMPAIGN + "/players/{userId}", campaign.getId(), sam.getId())));
        succeed(requests.asGameMaster(post(CAMPAIGN + "/players/{userId}", campaign.getId(), sam.getId())));

        assertThat(partsSeenBy(sam)).isNull();
        assertThat(partsSeenBy(kim)).containsExactly(debt.getId());
    }

    @Test
    void anotherCampaignIsNotTouchedWhenAPlayerLeaves() throws Exception {
        Campaign elsewhere = fixture.campaign("Beta", gameMaster, sam);
        JournalPage other = fixture.pageFor(elsewhere, JournalPageKind.OTHER, "Elsewhere", sam);
        succeed(requests.as(sam, put(CAMPAIGN + "/journal/pages/{pageId}/seen", elsewhere.getId(), other.getId())));

        succeed(requests.as(sam, post(CAMPAIGN + "/leave", campaign.getId())));

        assertThat(grantsOn(other)).hasSize(1);
        assertThat(entityManager.createQuery("SELECT s FROM JournalSeen s").getResultList()).hasSize(1);
    }

    @Test
    void aPlayerWhoIsAGameMasterForAWhileKeepsWhatTheyHad() throws Exception {
        succeed(requests.asGameMaster(post(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));
        succeed(requests.giveTo(JournalItemType.PAGE, harbor.getId(), only(sam, kim)));
        succeed(requests.asGameMaster(delete(CAMPAIGN + "/game-masters/{userId}", campaign.getId(), sam.getId())));

        assertThat(partsSeenBy(sam)).containsExactly(debt.getId());
    }

    // ==================== helpers ====================

    /** Changes something as an author who saw these readers. */
    private ResultActions changeFor(String readers, String type, String id, String audience) throws Exception {
        return requests.asGameMaster(put(AUDIENCE, campaign.getId()),
                "{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s, \"readers\": \"%s\" }"
                        .formatted(type, id, audience, readers));
    }

    private String readersOfHarbor() throws Exception {
        return JsonPath.read(succeed(requests.asGameMaster(get(CAMPAIGN + "/journal/gm/pages/{pageId}", campaign.getId(),
                harbor.getId()))), "$.readers");
    }

    private ResultActions undo(String change) throws Exception {
        return requests.asGameMaster(put(AUDIENCE + "/undo", campaign.getId()), change);
    }

    private void assertRefused(String change) throws Exception {
        long grants = count();
        undo(change).andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Edit Conflict"));
        assertThat(count()).isEqualTo(grants);
    }

    private static String only(User... players) {
        return "{ \"kind\": \"SOME\", \"userIds\": %s }".formatted(List.of(players).stream().map(User::getId).toList());
    }

    /** Compares everything but the state, the readers and the stamps, which say nothing by themselves. */
    private static void assertThatJson(String change, String expected) throws Exception {
        JsonAssert.comparator(JsonCompareMode.STRICT)
                .assertIsMatch(expected, withoutStamps(change).replaceAll(",?\"(state|readers)\":\"[^\"]*\"", ""));
    }

    /** Reads the harbor as a player: the IDs of the parts, null if the player doesn't have the page. */
    private List<String> partsSeenBy(User player) throws Exception {
        MockHttpServletResponse response = requests
                .as(player, get(CAMPAIGN + "/journal/pages/{pageId}", campaign.getId(), harbor.getId()))
                .andReturn().getResponse();
        return response.getStatus() == 404 ? null : JsonPath.read(response.getContentAsString(), "$.parts[*].id");
    }

    private List<JournalGrant> grantsOn(JournalPage page) {
        return grants("g.page.id = :id", page.getId());
    }

    private List<JournalGrant> grantsOn(JournalPart part) {
        return grants("g.part.id = :id", part.getId());
    }

    private List<JournalGrant> grantsOf(User player) {
        return grants("g.user.id = :id", player.getId());
    }

    private List<JournalGrant> grants(String condition, Object id) {
        return entityManager.createQuery("SELECT g FROM JournalGrant g WHERE " + condition, JournalGrant.class)
                .setParameter("id", id).getResultList();
    }

    private long count() {
        return entityManager.createQuery("SELECT COUNT(g) FROM JournalGrant g", Long.class).getSingleResult();
    }
}
