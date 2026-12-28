package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonAssert;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static com.aboff.core.model.enums.JournalAudienceKind.ALL;
import static com.aboff.core.model.enums.JournalAudienceKind.GM;
import static com.aboff.core.service.dh.journal.JournalRequests.body;
import static com.aboff.core.service.dh.journal.JournalRequests.stampsIn;
import static com.aboff.core.service.dh.journal.JournalRequests.withoutStamps;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the pages as game masters read and write them. Who may call the addresses is
 * in {@link JournalSecretsIntegrationTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalPageIntegrationTest {

    private static final String JOURNAL = "/api/dh/campaigns/{campaignId}/journal/gm";
    private static final String STATUS = "/api/dh/campaigns/{campaignId}/journal/status";
    private static final String PAGES = JOURNAL + "/pages";
    private static final String PAGE = PAGES + "/{pageId}";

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
    private CharacterSheet maren;
    private CharacterSheet npc;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("pages-gm", Role.USER);
        sam = fixture.person("pages-sam", Role.USER);
        kim = fixture.person("pages-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
        requests = new JournalRequests(mockMvc, fixture, campaign, gameMaster);
        maren = fixture.sheet("Maren", sam);
        campaign.getPlayerCharacters().add(maren);
        npc = fixture.sheet("Silas the smith", gameMaster);
        campaign.getNonPlayerCharacters().add(npc);
    }

    // ==================== GET /gm ====================

    @Test
    void theStartHasEverythingAGameMasterChoosesFrom() throws Exception {
        campaign.getPlayers().add(gameMaster);
        JournalPage session = fixture.openPage(campaign, JournalPageKind.SESSION, "The flood");
        session.setSessionNumber(6);
        session.setSessionDate(LocalDate.of(2026, 12, 20));
        JournalPage ofMaren = fixture.page(campaign, JournalPageKind.CHARACTER, "Old name");
        ofMaren.setCharacterSheet(maren);
        JournalPage silas = fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", sam);
        silas.setSummary("Runs the forge");
        silas.setCharacterSheet(npc);

        String revision = JsonPath.read(body(requests.asGameMaster(get(STATUS, campaign.getId()))), "$.revision");
        requests.asGameMaster(get(JOURNAL, campaign.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "campaignName": "Alpha", "revision": "%8$s", "isEnded": false,
                          "pages": [
                            { "id": "%1$s", "kind": "SESSION", "title": "The flood",
                              "session": { "number": 6, "date": "2026-12-20", "running": false }, "audience": { "kind": "ALL" } },
                            { "id": "%2$s", "kind": "CHARACTER", "title": "Maren", "audience": { "kind": "GM" } },
                            { "id": "%3$s", "kind": "PERSON", "title": "Silas", "summary": "Runs the forge",
                              "npc": { "sheetId": %4$d, "name": "Silas the smith" },
                              "audience": { "kind": "SOME", "userIds": [%5$d] } } ],
                          "characters": [ { "sheetId": %6$d, "name": "Maren", "level": 3, "pageId": "%2$s" } ],
                          "npcs": [ { "sheetId": %4$d, "name": "Silas the smith" } ],
                          "players": [
                            { "userId": %7$d, "name": "pages-kim", "characterNames": [] },
                            { "userId": %5$d, "name": "pages-sam", "characterNames": ["Maren"] } ],
                          "nextSessionNumber": 7, "fear": { "value": 0, "max": 12, "shared": false } }
                        """.formatted(session.getId(), ofMaren.getId(), silas.getId(), npc.getId(), sam.getId(),
                        maren.getId(), kim.getId(), revision), JsonCompareMode.STRICT));
    }

    @Test
    void theFirstSessionIsNumberOne() throws Exception {
        requests.asGameMaster(get(JOURNAL, campaign.getId())).andExpect(jsonPath("$.nextSessionNumber").value(1));
    }

    // ==================== GET /gm/pages/{pageId} ====================

    @Test
    void aPageHasAllPartsAsTypedAndSaysWhoTheyAreFor() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.PLACE, "The inn");
        JournalPart open = fixture.part(page, ALL, "Rooms", "See [nobody](page:zzzzzzzzzzzz)");
        JournalPart hidden = fixture.part(page, GM, null, "A cellar");

        String answer = body(requests.asGameMaster(get(PAGE, campaign.getId(), page.getId())).andExpect(status().isOk()));
        assertThat(stampsIn(answer)).containsOnlyKeys(page.getId(), open.getId(), hidden.getId());
        JsonAssert.comparator(JsonCompareMode.STRICT).assertIsMatch("""
                        { "id": "%s", "version": 0, "kind": "PLACE", "title": "The inn", "audience": { "kind": "ALL" },
                          "readers": "%s",
                          "parts": [
                            { "id": "%s", "heading": "Rooms", "text": "See [nobody](page:zzzzzzzzzzzz)",
                              "audience": { "kind": "ALL" } },
                            { "id": "%s", "text": "A cellar", "audience": { "kind": "GM" } } ],
                          "lines": [], "pins": [], "pictures": [], "mentionedIn": [] }
                        """.formatted(page.getId(), readersOf(page), open.getId(), hidden.getId()), withoutStamps(answer));
    }

    // ==================== POST /gm/pages ====================

    @Test
    void aNewPageIsHiddenAndItsPartsAreForWhoeverGetsIt() throws Exception {
        requests.asGameMaster(post(PAGES, campaign.getId()), """
                { "kind": "PERSON", "title": "  Silas ", "summary": " ", "sheetId": %d,
                  "parts": [ { "heading": "A debt", "text": "One\\r\\ntwo" },
                             { "text": "Secret", "audience": { "kind": "GM" } },
                             { "text": "Sam", "audience": { "kind": "SOME", "userIds": [%d] } } ] }
                """.formatted(npc.getId(), sam.getId()))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        { "version": 0, "kind": "PERSON", "title": "Silas", "audience": { "kind": "GM" },
                          "npc": { "sheetId": %d, "name": "Silas the smith" },
                          "parts": [
                            { "heading": "A debt", "text": "One\\ntwo", "audience": { "kind": "ALL" } },
                            { "text": "Secret", "audience": { "kind": "GM" } },
                            { "text": "Sam", "audience": { "kind": "SOME", "userIds": [%d] } } ],
                          "mentionedIn": [] }
                        """.formatted(npc.getId(), sam.getId())))
                .andExpect(jsonPath("$.summary").doesNotExist());
    }

    @Test
    void aPageNeedsOnlyKindAndTitle() throws Exception {
        requests.asGameMaster(post(PAGES, campaign.getId()), "{ \"kind\": \"FRAME\", \"title\": \"Our world\" }")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parts").isEmpty());
    }

    @Test
    void aSessionGetsTheNextNumberUnlessItSaysOne() throws Exception {
        fixture.page(campaign, JournalPageKind.SESSION, "Earlier").setSessionNumber(6);

        requests.asGameMaster(post(PAGES, campaign.getId()), "{ \"kind\": \"SESSION\", \"title\": \"A\" }")
                .andExpect(jsonPath("$.session.number").value(7));
        requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"SESSION\", \"title\": \"B\", \"session\": { \"date\": \"2026-12-20\" } }")
                .andExpect(jsonPath("$.session.number").value(8))
                .andExpect(jsonPath("$.session.date").value("2026-12-20"));
        requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"SESSION\", \"title\": \"C\", \"session\": { \"number\": 0 } }")
                .andExpect(jsonPath("$.session.number").value(0));
    }

    @Test
    void aCharactersPageIsCalledLikeTheCharacter() throws Exception {
        String id = idOf(requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"CHARACTER\", \"title\": \"Ignored\", \"sheetId\": %d }".formatted(maren.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Maren"))
                .andExpect(jsonPath("$.character.sheetId").value(maren.getId())));

        assertThat(page(id).getTitle()).isEqualTo("Maren");
    }

    @Test
    void whatDoesNotFitTheKindOrTheCampaignIsRefused() throws Exception {
        CharacterSheet stranger = fixture.sheet("Elsewhere", kim);

        assertRefused("{ \"title\": \"A\" }", "kind");
        assertRefused("{ \"kind\": \"DRAGON\", \"title\": \"A\" }", "kind");
        assertRefused("{ \"kind\": \"OTHER\" }", "title");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \" \\u0000 \" }", "title");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"%s\" }".formatted("a".repeat(201)), "title");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"summary\": \"%s\" }".formatted("a".repeat(301)), "summary");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"session\": { \"number\": 1 } }", "session");
        assertRefused("{ \"kind\": \"SESSION\", \"title\": \"A\", \"session\": { \"number\": -1 } }", "session.number");
        assertRefused("{ \"kind\": \"PLACE\", \"title\": \"A\", \"sheetId\": %d }".formatted(npc.getId()), "sheetId");
        assertRefused("{ \"kind\": \"PERSON\", \"title\": \"A\", \"sheetId\": %d }".formatted(maren.getId()), "sheetId");
        assertRefused("{ \"kind\": \"CHARACTER\", \"title\": \"A\" }", "sheetId");
        assertRefused("{ \"kind\": \"CHARACTER\", \"sheetId\": %d }".formatted(npc.getId()), "sheetId");
        assertRefused("{ \"kind\": \"CHARACTER\", \"sheetId\": %d }".formatted(stranger.getId()), "sheetId");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [ { } ] }", "parts[0].text");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [ { \"text\": \"%s\" } ] }"
                .formatted("a".repeat(50_001)), "parts[0].text");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [ { \"text\": \"a\", \"audience\": { } } ] }",
                "parts[0].audience.kind");
        assertRefused(("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [ { \"text\": \"a\", "
                + "\"audience\": { \"kind\": \"SOME\", \"userIds\": [%d] } } ] }").formatted(gameMaster.getId()),
                "parts[0].audience.userIds");
        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [%s] }".formatted(
                String.join(",", Collections.nCopies(101, "{ \"text\": \"a\" }"))), "parts");
    }

    @ParameterizedTest
    @EnumSource(value = JournalPageKind.class, names = {"MAP", "PICTURE"})
    void aMapOrPictureNeedsAPicture(JournalPageKind kind) throws Exception {
        assertRefused("{ \"kind\": \"%s\", \"title\": \"A\" }".formatted(kind), "pictureId");
    }

    @Test
    void aSheetHasOnePage() throws Exception {
        fixture.page(campaign, JournalPageKind.CHARACTER, "Maren").setCharacterSheet(maren);
        fixture.page(campaign, JournalPageKind.PERSON, "Silas").setCharacterSheet(npc);

        assertRefused("{ \"kind\": \"CHARACTER\", \"sheetId\": %d }".formatted(maren.getId()), "sheetId");
        assertRefused("{ \"kind\": \"PERSON\", \"title\": \"A\", \"sheetId\": %d }".formatted(npc.getId()), "sheetId");
    }

    @Test
    void aJournalHasAtMostAThousandPages() throws Exception {
        for (int i = 0; i < JournalLimits.PAGES; i++) {
            fixture.page(campaign, JournalPageKind.OTHER, "Page");
        }

        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\" }", "pages");
    }

    @Test
    void aJournalHasAtMostTwoMillionCharacters() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Long");
        for (int i = 0; i < 40; i++) {
            fixture.part(page, GM, i == 0 ? "ten letter" : null, "a".repeat(i == 0 ? 49_990 : 50_000));
        }

        assertRefused("{ \"kind\": \"OTHER\", \"title\": \"A\", \"parts\": [ { \"text\": \"a\" } ] }", "parts");
    }

    // ==================== PUT /gm/pages/{pageId} ====================

    @Test
    void aSaveReplacesTheWholePage() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        page.setSummary("Old");
        page.setCharacterSheet(npc);
        JournalPart first = fixture.part(page, ALL, "One", "first");
        JournalPart second = fixture.partFor(page, "Two", "second", sam);
        JournalPart gone = fixture.partFor(page, null, "gone", sam);

        requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()), """
                { "version": 0, "kind": "PLACE", "title": "The inn",
                  "parts": [ { "id": "%s", "text": "second, changed" }, { "text": "new" }, { "id": "%s", "heading": "One", "text": "first" } ] }
                """.formatted(second.getId(), first.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.kind").value("PLACE"))
                .andExpect(jsonPath("$.title").value("The inn"))
                .andExpect(jsonPath("$.summary").doesNotExist())
                .andExpect(jsonPath("$.npc").doesNotExist())
                .andExpect(jsonPath("$.parts[*].text", contains("second, changed", "new", "first")))
                .andExpect(jsonPath("$.parts[0].id").value(second.getId()))
                .andExpect(jsonPath("$.parts[0].heading").doesNotExist())
                .andExpect(jsonPath("$.parts[0].audience.userIds", contains(sam.getId().intValue())))
                .andExpect(jsonPath("$.parts[2].id").value(first.getId()));

        assertThat(entityManager.find(JournalPart.class, gone.getId())).isNull();
        assertThat(entityManager.createQuery("SELECT g FROM JournalGrant g", JournalGrant.class).getResultList())
                .extracting(JournalGrant::getTargetId).containsExactly(second.getId());
    }

    @ParameterizedTest
    @CsvSource({"GM, ALL", "ALL, GM"})
    void aNewPartIsHiddenIfThePageIsNot(JournalAudienceKind ofPage, String ofPart) throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        page.setAudience(ofPage);

        save(page, 0, "{ \"text\": \"new\" }").andExpect(jsonPath("$.parts[0].audience.kind").value(ofPart));
    }

    @Test
    void aNewPartIsHiddenIfSomebodyHasThePage() throws Exception {
        JournalPage page = fixture.pageFor(campaign, JournalPageKind.OTHER, "Page", sam);

        save(page, 0, "{ \"text\": \"new\" }").andExpect(jsonPath("$.parts[0].audience.kind").value("GM"));
    }

    @Test
    void anAudienceChosenInTheEditorIsSavedWithoutANewVersion() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.part(page, ALL, null, "text");

        save(page, 0, "{ \"id\": \"%s\", \"text\": \"text\", \"audience\": { \"kind\": \"GM\" } }".formatted(part.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.audience.kind").value("ALL"))
                .andExpect(jsonPath("$.parts[0].audience.kind").value("GM"))
                .andExpect(jsonPath("$.change.now[0].audience.kind").value("GM"))
                .andExpect(jsonPath("$.change.before[0].audience.kind").value("ALL"));
    }

    /** What the answer says about the change is all that is needed to undo it. */
    @Test
    void aSaveSaysWhichPartsItGaveToSomebody() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        String old = fixture.part(page, ALL, null, "old").getId();
        String given = fixture.part(page, GM, null, "given").getId();

        String answer = body(save(page, 0, """
                { "id": "%s", "text": "old, but longer" }, { "text": "hidden" },
                { "id": "%s", "text": "given", "audience": { "kind": "ALL" } },
                { "text": "new", "audience": { "kind": "SOME", "userIds": [%d] } }
                """.formatted(old, given, sam.getId()))
                .andExpect(jsonPath("$.change.now[*].audience.kind", contains("ALL", "SOME")))
                .andExpect(jsonPath("$.change.before[*].audience.kind", contains("GM", "GM")))
                .andExpect(jsonPath("$.change.now[0].id").value(given)));

        String change = answer.substring(answer.indexOf("\"change\":") + 9, answer.length() - 1);
        requests.asGameMaster(put(JOURNAL + "/audience/undo", campaign.getId()), change).andExpect(status().isOk());
        requests.asGameMaster(get(PAGE, campaign.getId(), page.getId()))
                .andExpect(jsonPath("$.change").doesNotExist())
                .andExpect(jsonPath("$.parts[*].audience.kind", contains("ALL", "GM", "GM", "GM")));
    }

    /** The editor cut a part in two; who sees it was changed on another screen in the meantime. */
    @Test
    void likePartTakesTheAudienceOfNow() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.part(page, ALL, null, "a\nb\nc");
        part.setAudience(JournalAudienceKind.SOME);
        fixture.grant(part, kim);
        LocalDateTime givenAt = part.getAudienceAt();

        String id = JsonPath.read(body(save(page, 0, """
                { "id": "%1$s", "text": "a", "audience": { "kind": "GM" } },
                { "text": "b", "audience": { "kind": "GM" } },
                { "text": "c", "likePart": "%1$s" }
                """.formatted(part.getId()))
                .andExpect(jsonPath("$.parts[0].audience.kind").value("GM"))
                .andExpect(jsonPath("$.parts[1].audience.kind").value("GM"))
                .andExpect(jsonPath("$.parts[2].audience.kind").value("SOME"))
                .andExpect(jsonPath("$.parts[2].audience.userIds", contains(kim.getId().intValue())))), "$.parts[2].id");

        assertThat(entityManager.find(JournalPart.class, id).getAudienceAt()).isEqualTo(givenAt);
    }

    @Test
    void aStaleSaveIsRefused() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.part(page, GM, null, "text");
        page.setVersion(3);

        save(page, 2, "{ \"id\": \"%s\", \"text\": \"other\" }".formatted(part.getId()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Edit Conflict"));

        entityManager.clear();
        assertThat(entityManager.find(JournalPart.class, part.getId()).getBody()).isEqualTo("text");
        assertThat(page(page.getId()).getVersion()).isEqualTo(3);
    }

    /** The page was given to somebody on another screen while this text was written. */
    @Test
    void aSaveForOtherReadersIsRefused() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.part(page, ALL, null, "text");
        String parts = "{ \"id\": \"%s\", \"text\": \"a secret\" }".formatted(part.getId());
        page.setAudience(JournalAudienceKind.ALL);

        saveFor("GM", page, 0, parts)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Readers Changed"));
        entityManager.clear();
        assertThat(entityManager.find(JournalPart.class, part.getId()).getBody()).isEqualTo("text");
        assertThat(page(page.getId()).getVersion()).isZero();

        saveFor(readersOf(page), page, 0, parts).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.readers").value(readersOf(page)));
    }

    @Test
    void aPageThatWasGivenAndTakenBackHasTheSameReadersAgain() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        page.setAudience(JournalAudienceKind.ALL);
        page.setAudience(JournalAudienceKind.GM);

        saveFor("GM", page, 0, "{ \"text\": \"new\" }").andExpect(status().isOk())
                .andExpect(jsonPath("$.readers").value("GM"));
    }

    /** While Sam runs the campaign, only game masters read the page that is for Sam. */
    @Test
    void aSaveIsRefusedOnceAGameMasterIsAPlayerAgain() throws Exception {
        JournalPage page = fixture.pageFor(campaign, JournalPageKind.OTHER, "Page", sam);
        String readBySam = readersOf(page);
        entityManager.find(Campaign.class, campaign.getId()).getGameMasters().add(entityManager.find(User.class, sam.getId()));
        assertThat(readersOf(page)).isEqualTo("GM");
        entityManager.find(Campaign.class, campaign.getId()).getGameMasters().remove(entityManager.find(User.class, sam.getId()));

        assertThat(readersOf(page)).isEqualTo(readBySam);
        saveFor("GM", page, 0, "{ \"text\": \"a secret\" }").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Readers Changed"));
    }

    @Test
    void theRepeatOfASaveIsAcceptedWhoeverReadsIt() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        String readers = readersOf(page);
        String parts = "{ \"text\": \"new\", \"audience\": { \"kind\": \"ALL\" } }";
        String id = JsonPath.read(body(saveFor(readers, page, 0, parts).andExpect(status().isOk())), "$.parts[0].id");
        assertThat(readersOf(page)).isNotEqualTo(readers);

        saveFor(readers, page, 0, parts).andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].id").value(id))
                .andExpect(jsonPath("$.readers").value(readersOf(page)));
        saveFor(readers, page, 0, parts.replace("new", "newer")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Edit Conflict"));
    }

    @Test
    void theRepeatOfASaveIsAccepted() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.partFor(page, "H", "a b", sam);
        String parts = """
                { "id": "%1$s", "heading": "H", "text": "a" }, { "text": "b", "likePart": "%1$s" }, { "text": "new " }
                """.formatted(part.getId());

        String answer = body(save(page, 0, parts).andExpect(jsonPath("$.version").value(1)));

        String withoutChange = withoutChange(answer);
        save(page, 0, parts).andExpect(status().isOk()).andExpect(content().json(withoutChange, JsonCompareMode.STRICT));
        save(page, 1, parts).andExpect(status().isOk()).andExpect(content().json(withoutChange, JsonCompareMode.STRICT));
    }

    /** The first save changes or deletes the part the new one is like, so it can't be compared again. */
    @ParameterizedTest
    @ValueSource(strings = {
            "{ 'id': 'ID', 'text': 'a', 'audience': { 'kind': 'GM' } }, ",
            ""
    })
    void theRepeatOfACutIsAccepted(String original) throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        JournalPart part = fixture.part(page, ALL, null, "a b c");
        String parts = (original + "{ 'text': 'b', 'audience': { 'kind': 'GM' } }, { 'text': 'c', 'likePart': 'ID' }")
                .replace("ID", part.getId()).replace('\'', '"');

        String answer = body(save(page, 0, parts).andExpect(status().isOk()));

        assertThat(answer).contains("\"version\":1");
        save(page, 0, parts).andExpect(status().isOk())
                .andExpect(content().json(withoutChange(answer), JsonCompareMode.STRICT));
        save(page, 0, parts.replace("\"c\"", "\"d\"")).andExpect(status().isConflict());
    }

    /** With the current version it isn't a repeat, so what it says about the audience counts. */
    @Test
    void likePartIsNotSkippedBecauseTheTextIsTheSame() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        fixture.part(page, ALL, null, "a");
        String hidden = fixture.part(page, GM, null, "b").getId();

        save(page, 0, "{ \"text\": \"a\", \"likePart\": \"%1$s\" }, { \"id\": \"%1$s\", \"text\": \"b\" }".formatted(hidden))
                .andExpect(jsonPath("$.parts[0].audience.kind").value("GM"));
    }

    @Test
    void aPartThatIsNotOnThePageIsAConflict() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        JournalPart elsewhere = fixture.part(fixture.page(campaign, JournalPageKind.OTHER, "Other"), GM, null, "text");

        save(page, 0, "{ \"id\": \"%s\", \"text\": \"a\" }".formatted(elsewhere.getId())).andExpect(status().isConflict());
        save(page, 0, "{ \"likePart\": \"%s\", \"text\": \"a\" }".formatted(elsewhere.getId())).andExpect(status().isConflict());
    }

    @Test
    void partsThatContradictThemselvesAreRefused() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        String id = fixture.part(page, GM, null, "text").getId();

        save(page, 0, "{ \"id\": \"%1$s\", \"text\": \"a\" }, { \"id\": \"%1$s\", \"text\": \"b\" }".formatted(id))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['parts[1].id']").exists());
        save(page, 0, "{ \"id\": \"%1$s\", \"text\": \"a\", \"likePart\": \"%1$s\" }".formatted(id))
                .andExpect(jsonPath("$.fieldErrors['parts[0].likePart']").exists());
        save(page, 0, "{ \"text\": \"a\", \"likePart\": \"%s\", \"audience\": { \"kind\": \"GM\" } }".formatted(id))
                .andExpect(jsonPath("$.fieldErrors['parts[0].likePart']").exists());
    }

    @Test
    void aSaveWithoutPartsIsRefusedInsteadOfDeletingThem() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");

        requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()), "{ \"kind\": \"OTHER\", \"title\": \"Page\" }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.parts").exists())
                .andExpect(jsonPath("$.fieldErrors.version").exists());
    }

    @ParameterizedTest
    @CsvSource({"SESSION, OTHER", "OTHER, SESSION", "PERSON, FRAME", "MAP, PLACE"})
    void onlySomeKindsCanBeExchanged(JournalPageKind from, JournalPageKind to) throws Exception {
        JournalPage page = fixture.page(campaign, from, "Page");

        requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()),
                "{ \"version\": 0, \"kind\": \"%s\", \"title\": \"Page\", \"parts\": [] }".formatted(to))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.kind").exists());
    }

    @Test
    void aMapTakesNoParts() throws Exception {
        JournalPage map = fixture.page(campaign, JournalPageKind.MAP, "Map");
        String body = "\"kind\": \"MAP\", \"title\": \"Map\", \"pictureId\": \"%s\", \"parts\": [ { \"text\": \"a\" } ] }"
                .formatted(fixture.picture(campaign, "Harbor").getId());

        requests.asGameMaster(put(PAGE, campaign.getId(), map.getId()), "{ \"version\": 0, " + body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.parts").exists());
        assertRefused("{ " + body, "parts");
    }

    // ==================== the picture of a page ====================

    @ParameterizedTest
    @EnumSource(value = JournalPageKind.class, names = {"MAP", "PICTURE", "PLACE"})
    void aPageCanHaveAPicture(JournalPageKind kind) throws Exception {
        String pictureId = fixture.picture(campaign, "Harbor").getId();

        requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"%s\", \"title\": \"A\", \"pictureId\": \"%s\" }".formatted(kind, pictureId))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        { "picture": { "id": "%s", "title": "Harbor", "width": 800, "height": 600 } }
                        """.formatted(pictureId)));
    }

    @Test
    void theSavedPictureIsTheOneThatWasSent() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        String first = fixture.picture(campaign, "One").getId();
        String second = fixture.picture(campaign, "Two").getId();

        savePicture(page, 0, first).andExpect(jsonPath("$.version").value(1)).andExpect(jsonPath("$.picture.id").value(first));
        savePicture(page, 0, first).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        savePicture(page, 0, second).andExpect(status().isConflict());
        savePicture(page, 1, second).andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.picture.id").value(second));
        save(page, 2, "").andExpect(jsonPath("$.version").value(3)).andExpect(jsonPath("$.picture").doesNotExist());
    }

    @Test
    void onlyAPictureOfThisCampaignCanBeUsed() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        String elsewhere = fixture.picture(fixture.campaign("Beta", gameMaster), "Elsewhere").getId();

        for (String pictureId : List.of(elsewhere, "zzzzzzzzzzzz", "")) {
            assertRefused("{ \"kind\": \"MAP\", \"title\": \"A\", \"pictureId\": \"%s\" }".formatted(pictureId), "pictureId");
            savePicture(page, 0, pictureId).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.pictureId").exists());
        }
    }

    @Test
    void aMapKeepsAPicture() throws Exception {
        JournalPage map = fixture.page(campaign, JournalPageKind.MAP, "Map");
        map.setPicture(fixture.picture(campaign, "Harbor"));

        requests.asGameMaster(put(PAGE, campaign.getId(), map.getId()),
                "{ \"version\": 0, \"kind\": \"MAP\", \"title\": \"Map\", \"parts\": [] }")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.pictureId").exists());
    }

    // ==================== the page of a character who left ====================

    /** The page is no longer tied to the character, so its title can be changed. */
    @Test
    void thePageOfACharacterWhoLeftHasATitleOfItsOwn() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.CHARACTER, "Maren");
        page.setCharacterSheet(maren);
        campaign.getPlayerCharacters().clear();

        requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()),
                "{ \"version\": 0, \"kind\": \"CHARACTER\", \"title\": \"Maren the lost\", \"parts\": [] }")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Maren the lost"));
    }

    // ==================== DELETE /gm/pages/{pageId} ====================

    @Test
    void aDeletedPageIsGoneWithEverythingOnIt() throws Exception {
        JournalPage page = fixture.pageFor(campaign, JournalPageKind.OTHER, "Page", sam);
        fixture.partFor(page, null, "text", sam);

        requests.asGameMaster(delete(PAGE, campaign.getId(), page.getId())).andExpect(status().isNoContent());

        for (String entity : List.of("JournalPage", "JournalPart", "JournalGrant")) {
            assertThat(entityManager.createQuery("SELECT COUNT(e) FROM " + entity + " e", Long.class)
                    .getSingleResult()).as(entity).isZero();
        }
        requests.asGameMaster(delete(PAGE, campaign.getId(), page.getId())).andExpect(status().isNotFound());
    }

    // ==================== an ended campaign ====================

    @Test
    void anEndedCampaignCanBeReadButNotChanged() throws Exception {
        JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        campaign.endCampaign();

        requests.asGameMaster(get(JOURNAL, campaign.getId())).andExpect(jsonPath("$.isEnded").value(true));
        requests.asGameMaster(get(PAGE, campaign.getId(), page.getId())).andExpect(status().isOk());
        for (ResultActions change : List.of(
                requests.asGameMaster(post(PAGES, campaign.getId()), "{ \"kind\": \"OTHER\", \"title\": \"A\" }"),
                save(page, 0, ""),
                requests.asGameMaster(delete(PAGE, campaign.getId(), page.getId())))) {
            change.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("Invalid Operation"));
        }
    }

    // ==================== the title of a character's page ====================

    @Test
    void thePageOfACharacterKeepsTheLastName() throws Exception {
        String pageId = idOf(requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"CHARACTER\", \"sheetId\": %d }".formatted(maren.getId())));

        rename("Maren the brave");
        assertThat(page(pageId).getTitle()).isEqualTo("Maren the brave");

        leave();
        requests.asGameMaster(get(PAGE, campaign.getId(), pageId))
                .andExpect(jsonPath("$.title").value("Maren the brave"))
                .andExpect(jsonPath("$.character").doesNotExist());

        rename("Somebody else");
        assertThat(page(pageId).getTitle()).isEqualTo("Maren the brave");
    }

    @Test
    void aCharacterWhoComesBackBringsTheirNewName() throws Exception {
        String pageId = idOf(requests.asGameMaster(post(PAGES, campaign.getId()),
                "{ \"kind\": \"CHARACTER\", \"sheetId\": %d }".formatted(maren.getId())));
        leave();
        rename("Maren the grey");

        String sheet = "/api/dh/campaigns/{campaignId}/character-sheets/{sheetId}/";
        requests.as(sam, post(sheet + "submit", campaign.getId(), maren.getId()))
                .andExpect(status().isOk());
        requests.asGameMaster(post(sheet + "approve", campaign.getId(), maren.getId()))
                .andExpect(status().isOk());
        leave();

        requests.asGameMaster(get(PAGE, campaign.getId(), pageId))
                .andExpect(jsonPath("$.title").value("Maren the grey"));
    }

    // ==================== helpers ====================

    private void rename(String name) throws Exception {
        requests.as(sam, put("/api/dh/character-sheets/{id}", maren.getId())
                .contentType(MediaType.APPLICATION_JSON).content("{ \"name\": \"%s\" }".formatted(name)))
                .andExpect(status().isOk());
    }

    private void leave() throws Exception {
        requests.as(sam, delete("/api/dh/campaigns/{campaignId}/character-sheets/{sheetId}",
                campaign.getId(), maren.getId()))
                .andExpect(status().isOk());
    }

    /** The repeat of a save changes nothing any more. */
    private static String withoutChange(String answer) {
        return answer.replaceFirst("\"now\":\\[.*],\"before\":\\[.*],\"state\"", "\"now\":[],\"before\":[],\"state\"");
    }

    private void assertRefused(String body, String field) throws Exception {
        requests.asGameMaster(post(PAGES, campaign.getId()), body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.fieldErrors['%s']".formatted(field)).exists());
    }

    /** Saves a page of the kind OTHER with this picture. */
    private ResultActions savePicture(JournalPage page, int version, String pictureId) throws Exception {
        return requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()),
                "{ \"version\": %d, \"kind\": \"OTHER\", \"title\": \"Page\", \"pictureId\": \"%s\", \"parts\": [] }"
                        .formatted(version, pictureId));
    }

    /** Saves a page of the kind OTHER with these parts. */
    private ResultActions save(JournalPage page, int version, String parts) throws Exception {
        return requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()),
                "{ \"version\": %d, \"kind\": \"OTHER\", \"title\": \"Page\", \"parts\": [ %s ] }".formatted(version, parts));
    }

    /** Saves as an author who saw these readers. */
    private ResultActions saveFor(String readers, JournalPage page, int version, String parts) throws Exception {
        return requests.asGameMaster(put(PAGE, campaign.getId(), page.getId()), """
                { "version": %d, "kind": "OTHER", "title": "Page", "readers": "%s", "parts": [ %s ] }
                """.formatted(version, readers, parts));
    }

    private String readersOf(JournalPage page) throws Exception {
        return JsonPath.read(body(requests.asGameMaster(get(PAGE, campaign.getId(), page.getId()))), "$.readers");
    }

    private String idOf(ResultActions answer) throws Exception {
        return JsonPath.read(body(answer), "$.id");
    }

    private JournalPage page(String id) {
        fixture.done();
        return entityManager.find(JournalPage.class, id);
    }
}
