package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;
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
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static com.aboff.core.service.dh.journal.JournalRequests.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for reading a journal: what the answers look like, and how the rows are stored.
 * What must not be in them is in {@link JournalSecretsIntegrationTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalReadingIntegrationTest {

    private static final String JOURNAL = "/api/dh/campaigns/{campaignId}/journal";
    private static final String PAGE = JOURNAL + "/pages/{pageId}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private SessionFactory sessionFactory;

    private JournalFixture fixture;
    private JournalRequests requests;
    private User gameMaster;
    private User sam;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("journal-gm", Role.USER);
        sam = fixture.person("journal-sam", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam);
        requests = new JournalRequests(mockMvc, fixture, campaign, gameMaster);
    }

    // ==================== GET /journal ====================

    @Test
    void anEmptyJournalHasEmptyLists() throws Exception {
        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "campaignName": "Alpha", "pages": [], "characters": [], "news": [] }
                        """))
                .andExpect(jsonPath("$.revision").isNotEmpty())
                .andExpect(jsonPath("$.lastTime").doesNotExist());
    }

    @Test
    void theStartListsPagesAndCharacters() throws Exception {
        CharacterSheet maren = fixture.sheet("Maren", sam);
        CharacterSheet bo = fixture.sheet("bo", sam);
        campaign.getPlayerCharacters().add(maren);
        campaign.getPlayerCharacters().add(bo);
        JournalPage session = fixture.openPage(campaign, JournalPageKind.SESSION, "The flood");
        session.setSessionNumber(6);
        session.setSessionDate(LocalDate.of(2026, 12, 20));
        JournalPage silas = fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", sam);
        silas.setSummary("Runs the inn");
        silas.setCharacterSheet(fixture.sheet("An NPC", gameMaster));
        JournalPage ofMaren = fixture.openPage(campaign, JournalPageKind.CHARACTER, "Old name");
        ofMaren.setCharacterSheet(maren);

        requests.as(sam, get(JOURNAL, campaign.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "campaignName": "Alpha", "revision": "%s", "news": [],
                          "pages": [
                            { "id": "%s", "kind": "SESSION", "title": "The flood",
                              "session": { "number": 6, "date": "2026-12-20", "running": false }, "forYou": false },
                            { "id": "%s", "kind": "CHARACTER", "title": "Maren", "forYou": false },
                            { "id": "%s", "kind": "PERSON", "title": "Silas", "summary": "Runs the inn", "forYou": true } ],
                          "characters": [
                            { "sheetId": %d, "name": "bo", "level": 3 },
                            { "sheetId": %d, "name": "Maren", "level": 3, "pageId": "%s" } ],
                          "lastTime": { "id": "%s", "title": "The flood",
                            "session": { "number": 6, "date": "2026-12-20", "running": false } } }
                        """.formatted(revision(), session.getId(), ofMaren.getId(), silas.getId(),
                        bo.getId(), maren.getId(), ofMaren.getId(), session.getId()),
                        JsonCompareMode.STRICT));
    }

    @Test
    void aDeletedCharacterIsNotListed() throws Exception {
        CharacterSheet maren = fixture.sheet("Maren", sam);
        campaign.getPlayerCharacters().add(maren);
        maren.softDelete();

        requests.as(sam, get(JOURNAL, campaign.getId())).andExpect(jsonPath("$.characters").isEmpty());
    }

    // ==================== GET /journal/pages/{pageId} ====================

    @Test
    void aPageHasItsPartsInOrderAndThePagesThatMentionIt() throws Exception {
        JournalPage silas = fixture.pageFor(campaign, JournalPageKind.PERSON, "Silas", sam);
        JournalPart second = fixture.part(silas, JournalAudienceKind.ALL, null, "Second");
        JournalPart first = fixture.partFor(silas, "A debt", "He owes [himself](page:%s)".formatted(silas.getId()), sam);
        first.setPosition(-1);
        JournalPage inn = fixture.openPage(campaign, JournalPageKind.PLACE, "The inn");
        fixture.part(inn, JournalAudienceKind.ALL, null, "Run by [Silas](page:%s)".formatted(silas.getId()));

        requests.as(sam, get(PAGE, campaign.getId(), silas.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        { "id": "%1$s", "kind": "PERSON", "title": "Silas", "forYou": true,
                          "parts": [
                            { "id": "%2$s", "heading": "A debt", "text": "He owes [himself](page:%1$s)", "forYou": true },
                            { "id": "%3$s", "text": "Second", "forYou": false } ],
                          "lines": [], "pins": [], "pictures": [],
                          "mentionedIn": [ { "id": "%4$s", "kind": "PLACE", "title": "The inn" } ] }
                        """.formatted(silas.getId(), first.getId(), second.getId(), inn.getId()),
                        JsonCompareMode.STRICT));
    }

    @Test
    void aCharactersPageShowsTheCharacter() throws Exception {
        CharacterSheet maren = fixture.sheet("Maren", sam);
        campaign.getPlayerCharacters().add(maren);
        JournalPage page = fixture.openPage(campaign, JournalPageKind.CHARACTER, "Old name");
        page.setCharacterSheet(maren);

        requests.as(sam, get(PAGE, campaign.getId(), page.getId()))
                .andExpect(jsonPath("$.title").value("Maren"))
                .andExpect(jsonPath("$.forYou").value(false))
                .andExpect(jsonPath("$.character.sheetId").value(maren.getId()))
                .andExpect(jsonPath("$.character.pageId").doesNotExist());
    }

    // ==================== who may ask ====================

    @Test
    void withoutSigningInThereIsNothing() throws Exception {
        fixture.done();
        mockMvc.perform(get(JOURNAL, campaign.getId())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(PAGE, campaign.getId(), "k3x9m2qp7d4w")).andExpect(status().isUnauthorized());
    }

    @Test
    void aGameMasterIsAskedWhoseJournalTheyWant() throws Exception {
        fixture.done();
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                get(JOURNAL, campaign.getId()),
                get(JOURNAL, campaign.getId()).param("as", gameMaster.getId().toString()),
                get(PAGE, campaign.getId(), "k3x9m2qp7d4w")}) {
            mockMvc.perform(request.with(signedInAs(gameMaster)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("Validation Failed"))
                    .andExpect(jsonPath("$.fieldErrors.as").exists());
        }
    }

    @Test
    void aPlayerWhoNamesSomebodyGetsNothing() throws Exception {
        requests.as(sam, get(JOURNAL, campaign.getId()).param("as", sam.getId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Entity Not Found"))
                .andExpect(jsonPath("$.message").value("Not found"));
    }

    @Test
    void anEndedCampaignCanStillBeRead() throws Exception {
        campaign.endCampaign();

        requests.as(sam, get(JOURNAL, campaign.getId())).andExpect(status().isOk());
    }

    @Test
    void aDeletedCampaignCannotBeRead() throws Exception {
        campaign.softDelete();

        requests.as(sam, get(JOURNAL, campaign.getId())).andExpect(status().isNotFound());
    }

    // ==================== the database ====================

    @Test
    void theNumberOfQueriesDoesNotGrowWithTheJournal() throws Exception {
        long queriesForOnePage = storePagesAndCountQueries(1);

        assertThat(storePagesAndCountQueries(20)).isEqualTo(queriesForOnePage);
    }

    @Test
    void idsAreRandomAndShort() {
        String first = fixture.page(campaign, JournalPageKind.OTHER, "One").getId();
        String second = fixture.page(campaign, JournalPageKind.OTHER, "Two").getId();

        assertThat(first).matches("[" + RandomIdGenerator.ALPHABET + "]{12}").isNotEqualTo(second);
    }

    @Test
    void deletingAPageTakesItsPartsAndGrantsWithIt() {
        JournalPage page = fixture.pageFor(campaign, JournalPageKind.OTHER, "One", sam);
        fixture.partFor(page, null, "text", sam);
        fixture.done();

        entityManager.createQuery("DELETE FROM JournalPage").executeUpdate();

        assertThat(count(JournalPart.class)).isZero();
        assertThat(count(JournalGrant.class)).isZero();
    }

    @Test
    void deletingASheetLeavesThePage() {
        JournalPage page = fixture.page(campaign, JournalPageKind.PERSON, "Silas");
        page.setCharacterSheet(fixture.sheet("An NPC", gameMaster));
        fixture.done();

        entityManager.createQuery("DELETE FROM CharacterSheet").executeUpdate();

        assertThat(entityManager.find(JournalPage.class, page.getId()).getCharacterSheet()).isNull();
    }

    // ==================== helpers ====================

    /** The revision as the status tells it, which has to be the same everywhere. */
    private String revision() throws Exception {
        return JsonPath.read(body(requests.as(sam, get(JOURNAL + "/status", campaign.getId()))), "$.revision");
    }

    private long storePagesAndCountQueries(int pages) throws Exception {
        for (int i = 0; i < pages; i++) {
            CharacterSheet sheet = fixture.sheet("Character " + i, sam);
            entityManager.find(Campaign.class, campaign.getId()).getPlayerCharacters().add(sheet);
            JournalPage page = fixture.pageFor(campaign, JournalPageKind.CHARACTER, "Page", sam);
            page.setCharacterSheet(sheet);
            fixture.partFor(page, null, "text", sam);
        }
        fixture.done();
        Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(get(JOURNAL, campaign.getId()).with(signedInAs(sam))).andExpect(status().isOk());
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private long count(Class<?> entity) {
        return entityManager.createQuery("SELECT COUNT(e) FROM " + entity.getSimpleName() + " e", Long.class)
                .getSingleResult();
    }
}
