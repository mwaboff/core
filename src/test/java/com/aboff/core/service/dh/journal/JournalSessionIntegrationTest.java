package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalChanged;
import com.aboff.core.event.JournalLineTyped;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for running a session, writing its lines and writing one live. What counts is
 * what the players can read afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
@RecordApplicationEvents
class JournalSessionIntegrationTest {

    private static final String JOURNAL = "/api/dh/campaigns/{campaignId}/journal";
    private static final String GM_PAGE = JOURNAL + "/gm/pages/{pageId}";
    private static final String SESSIONS = JOURNAL + "/gm/sessions";
    private static final String LINES = JOURNAL + "/gm/lines";
    private static final String LINE = LINES + "/{lineId}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ApplicationEvents events;

    private JournalFixture fixture;
    private User gameMaster;
    private User sam;
    private User kim;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("session-gm", Role.USER);
        sam = fixture.person("session-sam", Role.USER);
        kim = fixture.person("session-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
    }

    // ==================== sessions ====================

    @Test
    void aSessionStartsHiddenWithTheNextNumber() throws Exception {
        session(6);

        send(post(SESSIONS, campaign.getId()), "{ \"date\": \"2026-12-20\" }")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Session 7"))
                .andExpect(jsonPath("$.session.number").value(7))
                .andExpect(jsonPath("$.session.date").value("2026-12-20"))
                .andExpect(jsonPath("$.session.running").value(true))
                .andExpect(jsonPath("$.audience.kind").value("GM"))
                .andExpect(jsonPath("$.lines").isEmpty())
                .andExpect(jsonPath("$.shown").isEmpty());
    }

    @Test
    void linesCountForTheTextOfTheWholeJournal() throws Exception {
        start(6);
        String lineId = JsonPath.read(write("a", "GM"), "$.line.id");
        fillJournal();

        send(put(LINE, campaign.getId(), lineId), "{ \"text\": \"b\" }").andExpect(status().isOk());
        send(put(LINE, campaign.getId(), lineId), "{ \"text\": \"bb\" }")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.text").exists());
        send(post(LINES, campaign.getId()), line("c", "GM"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.text").exists());
    }

    @Test
    void aNewSessionEndsTheOneBefore() throws Exception {
        String first = start(6);
        String second = start(7);

        send(get(GM_PAGE, campaign.getId(), first)).andExpect(jsonPath("$.session.running").value(false));
        send(get(GM_PAGE, campaign.getId(), second)).andExpect(jsonPath("$.session.running").value(true));
    }

    @Test
    void startingTheSameSessionAgainStartsNoSecondOne() throws Exception {
        String session = start(6);

        assertThat(start(6)).isEqualTo(session);
    }

    @Test
    void aSessionCanBeEndedMoreThanOnce() throws Exception {
        String session = start(6);
        write("GM only", "GM");

        for (int i = 0; i < 2; i++) {
            send(delete(SESSIONS + "/running", campaign.getId())).andExpect(status().isNoContent());
        }

        send(get(GM_PAGE, campaign.getId(), session))
                .andExpect(jsonPath("$.session.running").value(false))
                .andExpect(jsonPath("$.lines[*].text", contains("GM only")));
    }

    @Test
    void deletingThePageOfTheRunningSessionEndsIt() throws Exception {
        String session = start(6);
        writeLive("Now");

        send(delete(GM_PAGE, campaign.getId(), session)).andExpect(status().isNoContent());

        fixture.done();
        assertThat(state().getRunningPage()).isNull();
        assertThat(state().getLiveLine()).isNull();
        send(post(LINES, campaign.getId()), line("Too late", "GM")).andExpect(status().isBadRequest());
    }

    // ==================== new lines ====================

    @Test
    void aLineForTheGameMasterIsSeenByNobodyElse() throws Exception {
        String session = start(6);

        send(post(LINES, campaign.getId()), line("They lie", "GM"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.line.text").value("They lie"))
                .andExpect(jsonPath("$.line.at").isNotEmpty())
                .andExpect(jsonPath("$.line.step").value(0))
                .andExpect(jsonPath("$.line.audience.kind").value("GM"))
                .andExpect(jsonPath("$.line.live").doesNotExist())
                .andExpect(jsonPath("$.change.now").isEmpty());

        assertThat(linesSeenBy(sam, session)).isNull();
    }

    @Test
    void aLineForEveryoneOpensItsSessionAndNothingElseOnIt() throws Exception {
        String session = start(6);
        JournalPage page = entityManager.find(JournalPage.class, session);
        fixture.part(page, JournalAudienceKind.ALL, null, "Prepared");
        write("They lie", "GM");

        String answer = write("The river runs backwards", "ALL");

        assertThat(linesSeenBy(sam, session)).containsExactly("The river runs backwards");
        read(get(JOURNAL + "/pages/{pageId}", campaign.getId(), session), sam).andExpect(jsonPath("$.parts").isEmpty());
        assertThat(JsonPath.<List<String>>read(answer, "$.change.now[*].type")).containsExactly("PAGE", "PART", "PART");
        assertThat(JsonPath.<List<String>>read(answer, "$.change.before[*].audience.kind"))
                .containsExactly("GM", "ALL", "GM");

        undo(answer);
        assertThat(linesSeenBy(sam, session)).isNull();
        assertThat(linesOf(session)).containsExactly("They lie", "The river runs backwards");
    }

    @Test
    void aSecondLineForEveryoneChangesOnlyItself() throws Exception {
        String session = start(6);
        write("One", "ALL");
        String answer = write("Two", "ALL");

        assertThat(JsonPath.<List<String>>read(answer, "$.change.now[*].id"))
                .containsExactly(JsonPath.<String>read(answer, "$.line.id"));
        undo(answer);
        assertThat(linesSeenBy(sam, session)).containsExactly("One");
    }

    @Test
    void aLineForOnePlayerIsSeenByThatPlayerOnly() throws Exception {
        String session = start(6);
        write("For everyone", "ALL");
        String id = JsonPath.read(write("For Sam", "GM"), "$.line.id");

        send(put(JOURNAL + "/gm/audience", campaign.getId()), """
                { "type": "PART", "id": "%s", "audience": { "kind": "SOME", "userIds": [%d] }, "openPage": true }
                """.formatted(id, sam.getId())).andExpect(status().isOk());

        assertThat(linesSeenBy(sam, session)).containsExactly("For everyone", "For Sam");
        assertThat(linesSeenBy(kim, session)).containsExactly("For everyone");
    }

    @Test
    void theRepeatOfALineIsNotWrittenAgain() throws Exception {
        String session = start(6);
        String body = "{ \"text\": \"Boom\", \"audience\": { \"kind\": \"ALL\" }, \"key\": \"abc\" }";
        String first = body(send(post(LINES, campaign.getId()), body));
        String repeat = body(send(post(LINES, campaign.getId()), body).andExpect(status().isCreated()));

        assertThat(JsonPath.<String>read(repeat, "$.line.id")).isEqualTo(JsonPath.<String>read(first, "$.line.id"));
        assertThat(JsonPath.<List<String>>read(repeat, "$.change.before[*].audience.kind")).containsExactly("GM");

        // Also when the answer was lost so long that another session runs.
        start(7);
        send(post(LINES, campaign.getId()), body).andExpect(status().isCreated());
        assertThat(count("JournalPart")).isEqualTo(1);

        undo(repeat);
        assertThat(linesSeenBy(sam, session)).isEmpty();
        send(post(LINES, campaign.getId()), body).andExpect(jsonPath("$.change.now").isEmpty());
    }

    @Test
    void theSameWordsCanBeWrittenTwice() throws Exception {
        String session = start(6);
        write("Boom", "GM");
        write("Boom", "GM");

        assertThat(linesOf(session)).containsExactly("Boom", "Boom");
    }

    @Test
    void aKeyBelongsToItsCampaign() throws Exception {
        Campaign elsewhere = fixture.campaign("Beta", gameMaster);
        JournalPage foreign = fixture.page(elsewhere, JournalPageKind.SESSION, "Foreign");
        asLine(fixture.part(foreign, JournalAudienceKind.GM, null, "Foreign")).setSentKey("abc");
        start(6);

        send(post(LINES, campaign.getId()), line("Mine", "GM").replaceFirst("}$", ", \"key\": \"abc\" }"))
                .andExpect(jsonPath("$.line.text").value("Mine"));
    }

    @Test
    void withoutARunningSessionThereIsNoLine() throws Exception {
        session(6);

        send(post(LINES, campaign.getId()), line("Nowhere", "GM"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid Operation"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{ 'audience': { 'kind': 'GM' } }                                     | text",
            "{ 'text': ' ', 'audience': { 'kind': 'ALL' } }                       | text",
            "{ 'text': 'a' }                                                      | audience",
            "{ 'text': 'a', 'audience': { 'kind': 'SOME', 'userIds': [1] } }      | audience.kind",
            "{ 'text': 'a', 'audience': { 'kind': 'GM' }, 'live': true }          | live",
            "{ 'text': 'a', 'audience': { 'kind': 'GM' }, 'key': 'KEYS' }         | key",
            "{ 'text': 'LONG', 'audience': { 'kind': 'GM' } }                     | text"
    }, quoteCharacter = '"')
    void aLineThatIsNotValidIsRefused(String body, String field) throws Exception {
        start(6);

        String sent = body.replace('\'', '"').replace("KEYS", "k".repeat(37)).replace("LONG", "a".repeat(2001));
        send(post(LINES, campaign.getId()), sent)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['%s']".formatted(field)).exists());
    }

    @Test
    void aSessionHasAtMostAThousandLines() throws Exception {
        JournalPage session = entityManager.find(JournalPage.class, start(6));
        for (int i = 0; i < 1000; i++) {
            fixture.persist(JournalPart.builder().page(session).isLine(true).position(i).body("a")
                    .audience(JournalAudienceKind.GM).audienceAt(session.getAudienceAt()).build());
        }

        send(post(LINES, campaign.getId()), line("One more", "GM"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.text").exists());
    }

    // ==================== changing and deleting lines ====================

    @Test
    void aLineCanBeChangedAlsoAfterTheSession() throws Exception {
        String session = start(6);
        String id = JsonPath.read(write("Tpyo", "ALL"), "$.line.id");
        send(delete(SESSIONS + "/running", campaign.getId()));

        send(put(LINE, campaign.getId(), id), "{ \"text\": \"Typo\" }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("Typo"))
                .andExpect(jsonPath("$.audience.kind").value("ALL"));

        assertThat(linesSeenBy(sam, session)).containsExactly("Typo");
        send(put(LINE, campaign.getId(), id), "{ \"text\": \"\" }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.text").exists());
    }

    @Test
    void aDeletedLineIsGone() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("Now"), "$.line.id");

        send(delete(LINE, campaign.getId(), id)).andExpect(status().isNoContent());

        assertThat(linesOf(session)).isEmpty();
        assertThat(state().getLiveLine()).isNull();
        send(delete(LINE, campaign.getId(), id)).andExpect(status().isNotFound());
    }

    @Test
    void anotherPartOfAPageIsNoLine() throws Exception {
        JournalPage page = entityManager.find(JournalPage.class, start(6));
        String part = fixture.part(page, JournalAudienceKind.GM, null, "Recap").getId();

        send(put(LINE, campaign.getId(), part), "{ \"text\": \"a\" }").andExpect(status().isNotFound());
        send(delete(LINE, campaign.getId(), part)).andExpect(status().isNotFound());
    }

    @Test
    void savingThePageLeavesTheLinesAlone() throws Exception {
        String session = start(6);
        String id = JsonPath.read(write("A line", "ALL"), "$.line.id");

        String page = """
                { "version": %d, "kind": "SESSION", "title": "The flood", "session": { "number": 6 }, "parts": [ %s ] }
                """;
        send(put(GM_PAGE, campaign.getId(), session), page.formatted(0, "{ \"text\": \"The recap\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[*].text", contains("The recap")))
                .andExpect(jsonPath("$.lines[*].text", contains("A line")));
        send(put(GM_PAGE, campaign.getId(), session), page.formatted(1, "{ \"id\": \"%s\", \"text\": \"a\" }".formatted(id)))
                .andExpect(status().isConflict());
    }

    // ==================== the live line ====================

    @Test
    void everyoneReadsTheLiveLineWhileItIsWritten() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("T"), "$.line.id");
        events.clear();

        type(id, "The river runs ba", true, 1)
                .andExpect(jsonPath("$.live").value(true))
                .andExpect(jsonPath("$.step").value(1));

        assertThat(linesSeenBy(sam, session)).containsExactly("The river runs ba (live)");
        assertThat(typed()).containsExactly(
                new JournalLineTyped(campaign.getId(), session, id, "The river runs ba", true, 1));
        assertThat(events.stream(JournalChanged.class)).isEmpty();
    }

    @Test
    void doneMakesItAnOrdinaryLine() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("T"), "$.line.id");
        events.clear();

        type(id, "The river runs backwards.", false, 1).andExpect(jsonPath("$.live").doesNotExist());

        assertThat(linesSeenBy(sam, session)).containsExactly("The river runs backwards.");
        assertThat(typed()).extracting(JournalLineTyped::isLive).containsExactly(false);
        assertThat(events.stream(JournalChanged.class)).hasSize(1);
    }

    /** "Undo" after "Done": the text stays for the game master. */
    @Test
    void theLiveLineCanBeTakenBackAfterItHasGrown() throws Exception {
        String session = start(6);
        String answer = writeLive("T");
        String id = JsonPath.read(answer, "$.line.id");
        type(id, "The river", true, 1);
        type(id, "The river runs", false, 2);

        undo(answer);

        assertThat(linesSeenBy(sam, session)).isNull();
        assertThat(linesOf(session)).containsExactly("The river runs");
    }

    @Test
    void theLiveLineIsSentWithoutLinks() throws Exception {
        JournalPage secret = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        String session = start(6);
        String id = JsonPath.read(writeLive("T"), "$.line.id");
        events.clear();

        type(id, "Ask [him](page:" + secret.getId(), true, 1);
        type(id, "Ask [him](page:%s)".formatted(secret.getId()), true, 2);

        assertThat(typed()).extracting(JournalLineTyped::text).containsExactly("Ask him", "Ask him");
        assertThat(linesSeenBy(sam, session)).containsExactly("Ask him (live)");
    }

    /** The browser gave up on a request that arrives after all. */
    @Test
    void textThatArrivesLateChangesNothing() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("T"), "$.line.id");
        type(id, "The river", true, 2);
        events.clear();

        type(id, "The", true, 1).andExpect(status().isOk()).andExpect(jsonPath("$.text").value("The river"));
        type(id, "The rover", true, 2).andExpect(jsonPath("$.text").value("The river"));
        type(id, "The river runs", false, 4);
        type(id, "The river ru", true, 3).andExpect(jsonPath("$.live").doesNotExist());

        assertThat(linesSeenBy(sam, session)).containsExactly("The river runs");
        assertThat(typed()).hasSize(1);
    }

    @Test
    void aLiveLineThatWasForgottenIsNoLongerLiveButCanGoOn() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("The"), "$.line.id");
        state().setLiveAt(state().getLiveAt().minusSeconds(31));

        assertThat(linesSeenBy(sam, session)).containsExactly("The");

        type(id, "The river", true, 1).andExpect(jsonPath("$.live").value(true));
        assertThat(linesSeenBy(sam, session)).containsExactly("The river (live)");
    }

    @ParameterizedTest
    @CsvSource({ "PART", "PAGE" })
    void whatIsWrittenAfterTheLineWasHiddenStaysHidden(String type) throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("The"), "$.line.id");
        String audience = "{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": { \"kind\": \"%s\" } }";
        String target = type.equals("PAGE") ? session : id;
        send(put(JOURNAL + "/gm/audience", campaign.getId()), audience.formatted(type, target, "GM"));
        events.clear();

        type(id, "The secret", true, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("The secret"))
                .andExpect(jsonPath("$.live").doesNotExist());

        assertThat(typed()).isEmpty();
        assertThat(events.stream(JournalChanged.class)).hasSize(1);
        assertThat(linesSeenBy(sam, session)).isIn(null, List.of());

        // Given again it is an ordinary line, and typing goes to nobody live.
        send(put(JOURNAL + "/gm/audience", campaign.getId()), audience.formatted(type, target, "ALL"));
        type(id, "The secret is", true, 2).andExpect(jsonPath("$.live").doesNotExist());
        assertThat(typed()).isEmpty();
    }

    @Test
    void anotherLiveLineAndTheEndOfTheSessionEndIt() throws Exception {
        String session = start(6);
        String first = JsonPath.read(writeLive("One"), "$.line.id");
        String second = JsonPath.read(writeLive("Two"), "$.line.id");
        assertThat(linesSeenBy(sam, session)).containsExactly("One", "Two (live)");
        type(first, "One more", true, 1).andExpect(jsonPath("$.live").doesNotExist());

        start(7);
        assertThat(linesSeenBy(sam, session)).containsExactly("One more", "Two");
        type(second, "Two more", true, 1).andExpect(jsonPath("$.live").doesNotExist());
    }

    @Test
    void anEmptyLiveLineIsLeftToNobody() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("T"), "$.line.id");
        type(id, "", true, 1).andExpect(status().isOk());
        assertThat(linesSeenBy(sam, session)).containsExactly(" (live)");
        type(id, "", false, 2).andExpect(status().isBadRequest());

        writeLive("Another");
        assertThat(linesOf(session)).containsExactly("Another");

        type(state().getLiveLine().getId(), "  ", true, 1);
        send(delete(SESSIONS + "/running", campaign.getId())).andExpect(status().isNoContent());
        assertThat(linesOf(session)).isEmpty();
    }

    // ==================== who may ====================

    @Test
    void anEndedCampaignIsNotPlayedAnyMore() throws Exception {
        String session = start(6);
        String id = JsonPath.read(writeLive("Now"), "$.line.id");
        fixture.done();
        entityManager.find(Campaign.class, campaign.getId()).endCampaign();

        for (ResultActions refused : List.of(
                send(post(SESSIONS, campaign.getId()), "{}"),
                send(delete(SESSIONS + "/running", campaign.getId())),
                send(post(LINES, campaign.getId()), line("a", "GM")),
                type(id, "a", true, 1),
                send(delete(LINE, campaign.getId(), id)))) {
            refused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Invalid Operation"));
        }

        assertThat(linesSeenBy(sam, session)).containsExactly("Now");
        read(get(JOURNAL, campaign.getId()), sam)
                .andExpect(jsonPath("$.pages[0].session.running").value(false))
                .andExpect(jsonPath("$.lastTime.id").value(session));
    }

    // ==================== the readers the author saw ====================

    /** A line that was given to everyone on another screen must not get a secret. */
    @Test
    void aTextForOtherReadersIsRefused() throws Exception {
        String session = start(6);
        String id = JsonPath.read(write("They arrive", "GM"), "$.line.id");
        assertThat(readersOf(session)).containsExactly("GM");
        give("PART", id, "{ \"kind\": \"ALL\" }", true);

        typeFor("GM", id, "They lie").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Readers Changed"));
        assertThat(linesOf(session)).containsExactly("They arrive");
        typeFor("GM", id, "They arrive").andExpect(status().isOk());

        String readers = readersOf(session).getFirst();
        typeFor(readers, id, "They leave").andExpect(status().isOk()).andExpect(jsonPath("$.readers").value(readers));
        assertThat(linesSeenBy(sam, session)).containsExactly("They leave");
    }

    @Test
    void whoHasTheSessionCountsForTheReadersOfItsLines() throws Exception {
        String session = start(6);
        String id = JsonPath.read(write("They arrive", "ALL"), "$.line.id");
        String readByAll = readersOf(session).getFirst();

        give("PAGE", session, "{ \"kind\": \"GM\" }", false);
        assertThat(readersOf(session)).containsExactly("GM");
        typeFor("GM", id, "They lie").andExpect(status().isOk());

        give("PAGE", session, "{ \"kind\": \"ALL\" }", false);
        assertThat(readersOf(session)).containsExactly(readByAll);
        typeFor("GM", id, "All of them").andExpect(status().isConflict());
    }

    /** What arrives late changes nothing, so it isn't refused either. */
    @Test
    void theLiveLineIsCheckedAsWell() throws Exception {
        String session = start(6);
        String answer = writeLive("T");
        String id = JsonPath.read(answer, "$.line.id");
        String seen = JsonPath.read(answer, "$.line.readers");
        typeFor(seen, id, "They", 3).andExpect(status().isOk())
                .andExpect(jsonPath("$.live").value(true)).andExpect(jsonPath("$.step").value(3));

        give("PART", id, "{ \"kind\": \"GM\" }", false);

        typeFor(seen, id, "The", 2).andExpect(status().isOk()).andExpect(jsonPath("$.text").value("They"));
        typeFor(seen, id, "They lie", 4).andExpect(status().isConflict());
        assertThat(linesOf(session)).containsExactly("They");
        typeFor("GM", id, "They lie", 4).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(4));
    }

    // ==================== helpers ====================

    private void give(String type, String id, String audience, boolean opensPage) throws Exception {
        send(put(JOURNAL + "/gm/audience", campaign.getId()),
                "{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s, \"openPage\": %b }"
                        .formatted(type, id, audience, opensPage)).andExpect(status().isOk());
    }

    /** Changes a line as an author who saw these readers. */
    private ResultActions typeFor(String readers, String lineId, String text) throws Exception {
        return send(put(LINE, campaign.getId(), lineId),
                "{ \"text\": \"%s\", \"readers\": \"%s\" }".formatted(text, readers));
    }

    private ResultActions typeFor(String readers, String lineId, String text, int step) throws Exception {
        return send(put(LINE, campaign.getId(), lineId),
                "{ \"text\": \"%s\", \"live\": true, \"step\": %d, \"readers\": \"%s\" }".formatted(text, step, readers));
    }

    /** Those of each line. */
    private List<String> readersOf(String pageId) throws Exception {
        return JsonPath.read(body(send(get(GM_PAGE, campaign.getId(), pageId))), "$.lines[*].readers");
    }


    private void session(int number) {
        fixture.page(campaign, JournalPageKind.SESSION, "Session " + number).setSessionNumber(number);
    }

    /** Two million characters, the last of them free. */
    private void fillJournal() {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Long");
        for (int i = 0; i < 40; i++) {
            fixture.part(page, JournalAudienceKind.GM, null, "a".repeat(i == 0 ? 49_999 : 50_000));
        }
    }

    private String start(int number) throws Exception {
        return JsonPath.read(body(send(post(SESSIONS, campaign.getId()), "{ \"number\": %d }".formatted(number))
                .andExpect(status().isCreated())), "$.id");
    }

    private static String line(String text, String audience) {
        return "{ \"text\": \"%s\", \"audience\": { \"kind\": \"%s\" } }".formatted(text, audience);
    }

    private String write(String text, String audience) throws Exception {
        return body(send(post(LINES, campaign.getId()), line(text, audience)).andExpect(status().isCreated()));
    }

    private String writeLive(String text) throws Exception {
        String line = line(text, "ALL").replaceFirst("}$", ", \"live\": true }");
        return body(send(post(LINES, campaign.getId()), line)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.line.live").value(true)));
    }

    private ResultActions type(String lineId, String text, boolean isLive, int step) throws Exception {
        return send(put(LINE, campaign.getId(), lineId),
                "{ \"text\": \"%s\", \"live\": %b, \"step\": %d }".formatted(text, isLive, step));
    }

    /** Sends back the change in an answer. */
    private void undo(String answer) throws Exception {
        String change = answer.substring(answer.indexOf("\"change\":") + 9, answer.length() - 1);
        send(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change).andExpect(status().isOk());
    }

    /** The lines a player reads, null if the player doesn't have the page. */
    private List<String> linesSeenBy(User player, String pageId) throws Exception {
        String body = body(read(get(JOURNAL + "/pages/{pageId}", campaign.getId(), pageId), player));
        if (body.contains("\"error\"")) {
            return null;
        }
        return JsonPath.<List<Map<String, Object>>>read(body, "$.lines").stream()
                .map(line -> line.get("text") + (line.containsKey("live") ? " (live)" : ""))
                .toList();
    }

    private List<String> linesOf(String pageId) throws Exception {
        return JsonPath.read(body(send(get(GM_PAGE, campaign.getId(), pageId))), "$.lines[*].text");
    }

    private List<JournalLineTyped> typed() {
        return events.stream(JournalLineTyped.class).toList();
    }

    private JournalState state() {
        return entityManager.find(JournalState.class, campaign.getId());
    }

    private long count(String entity) {
        return entityManager.createQuery("SELECT COUNT(e) FROM " + entity + " e", Long.class).getSingleResult();
    }

    private static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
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
