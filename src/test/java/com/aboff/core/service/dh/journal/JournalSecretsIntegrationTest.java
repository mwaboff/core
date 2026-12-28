package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.SearchIndexed;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.entity.dh.JournalShowing;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.aboff.core.service.dh.journal.JournalFixture.asLine;
import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static com.aboff.core.service.dh.journal.JournalRequests.stampsIn;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Looks for secrets in raw answers. One campaign is full of hidden things that all contain a marker
 * word; everybody who might ask calls every address, and no answer may contain a marker or the ID of
 * something hidden from them.
 * <p>
 * <strong>A new endpoint below {@code /journal}</strong> goes into {@link #calls()}; the test fails
 * until it is there. <strong>A new kind of thing in the journal</strong> goes into
 * {@link #storeSecrets()}: hidden with {@link #MARKER} in every text it has and its ID in
 * {@link #hiddenFromAll}, and once more for Sam alone with {@link #SAM_ONLY} and {@link #onlyForSam}.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalSecretsIntegrationTest {

    /** Stands in everything that no player may see. */
    private static final String MARKER = "Zanzibar";

    /** Stands in everything that only Sam may see. */
    private static final String SAM_ONLY = "Samarkand";

    /**
     * The name of an NPC. The journal never tells a player that somebody has a sheet; elsewhere only
     * moderators and above learn it.
     */
    private static final String NPC = "Timbuktu";

    private static final String CAMPAIGN = "/api/dh/campaigns/{campaignId}";
    private static final String JOURNAL = CAMPAIGN + "/journal";
    private static final String UNKNOWN_ID = "zzzzzzzzzzzz";

    /** Where the pins are that no player may see, and those only Sam may see. */
    private static final double HIDDEN_PLACE = 0.123456789;
    private static final double PLACE_FOR_SAM = 0.987654321;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private PictureFolder pictureFolder;

    private JournalFixture fixture;

    private User gameMaster;
    private User sam;
    private User kim;
    private User adminWhoPlays;
    private User adminFromOutside;
    private User stranger;
    private User kicked;

    private Campaign campaign;
    private CharacterSheet character;
    private CharacterSheet npc;
    private JournalPage harbor;
    private JournalPage silas;
    private JournalPage pageForSam;
    private JournalPage session;
    private JournalPage map;
    private JournalPart partForSam;
    private JournalPart lineForSam;
    private JournalPart liveLine;
    private JournalPin pinForSam;
    private JournalPicture pictureForAll;
    private JournalPicture pictureOnPageForSam;
    private JournalPicture pictureInPartForSam;
    private JournalPicture pictureInText;
    private JournalPicture pictureInLine;
    private JournalPicture pictureInLineForSam;

    /** A page, a line, a picture, a map and a pin of another campaign. */
    private final List<String> foreignIds = new ArrayList<>();

    /** IDs no player may ever read. */
    private final List<String> hiddenFromAll = new ArrayList<>();

    /** IDs only Sam may read. */
    private final List<String> onlyForSam = new ArrayList<>();

    /**
     * One request that everybody makes.
     *
     * @param pattern the address as the controller declares it
     * @param body the JSON to send, or null
     * @param files the files to send, or none
     * @param variables the values for its placeholders
     */
    private record Call(HttpMethod method, String pattern, String body, List<MockMultipartFile> files,
                        Object[] variables) {

        Call(HttpMethod method, String pattern, Object... variables) {
            this(method, pattern, null, List.of(), variables);
        }

        Call withBody(String json) {
            return new Call(method, pattern, json, files, variables);
        }

        Call withFiles(MockMultipartFile... sent) {
            return new Call(method, pattern, body, List.of(sent), variables);
        }

        String endpoint() {
            return method + " " + pattern.replaceFirst("\\?.*", "");
        }
    }

    /** What came back, without the parts that repeat the request or change with time. */
    private record Answer(int status, String body, String headers) {
    }

    /** Every endpoint of the journal, and the others that show something of a campaign. */
    private List<Call> calls() {
        List<Call> calls = new ArrayList<>(journalCalls());
        calls.add(new Call(HttpMethod.GET, CAMPAIGN + "?expand=all", campaign.getId()));
        calls.add(new Call(HttpMethod.GET, "/api/dh/campaigns/mine?expand=all"));
        calls.add(new Call(HttpMethod.GET, "/api/dh/character-sheets/{id}?expand=all", character.getId()));
        calls.add(new Call(HttpMethod.GET, "/api/dh/character-sheets/{id}?expand=all", npc.getId()));
        calls.add(new Call(HttpMethod.GET, "/api/dh/character-sheets?size=100"));
        return calls;
    }

    private List<Call> journalCalls() {
        List<Call> calls = new ArrayList<>(readerCalls());
        calls.addAll(gameMasterCalls());
        calls.add(new Call(HttpMethod.GET, JOURNAL + "/status", campaign.getId()));
        for (String pageId : allPageIds()) {
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/pages/{pageId}/seen", campaign.getId(), pageId));
            calls.add(new Call(HttpMethod.POST, JOURNAL + "/pages/{mapId}/pings", campaign.getId(), pageId)
                    .withBody("{ \"x\": 0.5, \"y\": 0.5 }"));
        }
        for (String pictureId : allPictureIds()) {
            calls.add(new Call(HttpMethod.GET, JOURNAL + "/pictures/{pictureId}", campaign.getId(), pictureId));
            calls.add(new Call(HttpMethod.GET, JOURNAL + "/pictures/{pictureId}?size=small", campaign.getId(), pictureId));
        }
        return calls;
    }

    /** What players call, and game masters who read as one of them. */
    private List<Call> readerCalls() {
        List<Call> calls = new ArrayList<>();
        calls.add(new Call(HttpMethod.GET, JOURNAL, campaign.getId()));
        calls.add(new Call(HttpMethod.GET, JOURNAL + "/table", campaign.getId()));
        for (String pageId : allPageIds()) {
            calls.add(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), pageId));
        }
        for (String word : List.of(MARKER, SAM_ONLY, NPC, "words", "harbor", "page", "chart")) {
            calls.add(new Call(HttpMethod.GET, JOURNAL + "/search?q=" + word, campaign.getId()));
        }
        return calls;
    }

    /** What only game masters may call. The bodies are valid, so that nothing but the caller is wrong. */
    private List<Call> gameMasterCalls() {
        List<Call> calls = new ArrayList<>();
        calls.add(new Call(HttpMethod.GET, JOURNAL + "/gm", campaign.getId()));
        calls.add(new Call(HttpMethod.GET, JOURNAL + "/gm/search?q=" + MARKER, campaign.getId()));
        calls.add(new Call(HttpMethod.POST, JOURNAL + "/gm/pages", campaign.getId())
                .withBody("{ \"kind\": \"OTHER\", \"title\": \"Mine\" }"));
        for (String pageId : allPageIds()) {
            calls.add(new Call(HttpMethod.GET, JOURNAL + "/gm/pages/{pageId}", campaign.getId(), pageId));
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/pages/{pageId}", campaign.getId(), pageId)
                    .withBody("{ \"version\": 0, \"kind\": \"OTHER\", \"title\": \"Mine\", \"parts\": [] }"));
            calls.add(new Call(HttpMethod.DELETE, JOURNAL + "/gm/pages/{pageId}", campaign.getId(), pageId));
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/table", campaign.getId())
                    .withBody("{ \"pageId\": \"%s\", \"share\": true }".formatted(pageId)));
            calls.add(new Call(HttpMethod.POST, JOURNAL + "/gm/pages/{mapId}/pins", campaign.getId(), pageId)
                    .withBody("{ \"x\": 0.5, \"y\": 0.5 }"));
        }
        for (String pinId : allPinIds()) {
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/pins/{pinId}", campaign.getId(), pinId)
                    .withBody("{ \"x\": 0.5, \"y\": 0.5 }"));
            calls.add(new Call(HttpMethod.DELETE, JOURNAL + "/gm/pins/{pinId}", campaign.getId(), pinId));
        }
        calls.add(new Call(HttpMethod.DELETE, JOURNAL + "/gm/table", campaign.getId()));
        calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/fear", campaign.getId()).withBody("{ \"shared\": true }"));
        calls.add(new Call(HttpMethod.POST, JOURNAL + "/gm/sessions", campaign.getId()).withBody("{ }"));
        calls.add(new Call(HttpMethod.DELETE, JOURNAL + "/gm/sessions/running", campaign.getId()));
        calls.add(new Call(HttpMethod.POST, JOURNAL + "/gm/lines", campaign.getId())
                .withBody("{ \"text\": \"Mine\", \"audience\": { \"kind\": \"ALL\" }, \"live\": true }"));
        for (String lineId : allLineIds()) {
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/lines/{lineId}", campaign.getId(), lineId)
                    .withBody("{ \"text\": \"Mine\", \"live\": true }"));
            calls.add(new Call(HttpMethod.DELETE, JOURNAL + "/gm/lines/{lineId}", campaign.getId(), lineId));
        }
        calls.add(new Call(HttpMethod.POST, JOURNAL + "/gm/pictures", campaign.getId())
                .withFiles(TestPictures.large(TestPictures.jpeg(8, 8)), TestPictures.small(TestPictures.jpeg(8, 8))));
        for (String pictureId : allPictureIds()) {
            calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/pictures/{pictureId}", campaign.getId(), pictureId)
                    .withBody("{ \"title\": \"Mine\" }"));
        }
        String hiddenPage = "{ \"type\": \"PAGE\", \"id\": \"%s\", \"audience\": { \"kind\": \"%s\" } }";
        String asItIs = hiddenPage.formatted(hiddenFromAll.getFirst(), "GM");
        String forEveryone = hiddenPage.formatted(hiddenFromAll.getFirst(), "ALL");
        calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/audience", campaign.getId()).withBody(forEveryone));
        calls.add(new Call(HttpMethod.PUT, JOURNAL + "/gm/audience/undo", campaign.getId())
                .withBody("{ \"now\": [%s], \"before\": [%s] }".formatted(asItIs, forEveryone)));
        return calls;
    }

    /** Pages of every kind of audience, one of another campaign and one that doesn't exist. */
    private List<String> allPageIds() {
        return Stream.concat(
                entityManager.createQuery("SELECT p.id FROM JournalPage p", String.class).getResultStream(),
                Stream.of(UNKNOWN_ID)).toList();
    }

    private List<String> allLineIds() {
        return Stream.concat(
                entityManager.createQuery("SELECT p.id FROM JournalPart p WHERE p.isLine = TRUE", String.class)
                        .getResultStream(),
                Stream.of(UNKNOWN_ID)).toList();
    }

    private List<String> allPinIds() {
        return Stream.concat(
                entityManager.createQuery("SELECT p.id FROM JournalPin p", String.class).getResultStream(),
                Stream.of(UNKNOWN_ID)).toList();
    }

    private List<String> allPictureIds() {
        return Stream.concat(
                entityManager.createQuery("SELECT p.id FROM JournalPicture p", String.class).getResultStream(),
                Stream.of(UNKNOWN_ID)).toList();
    }

    @BeforeEach
    void storeSecrets() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("secrets-gm", Role.USER);
        sam = fixture.person("secrets-sam", Role.USER);
        kim = fixture.person("secrets-kim", Role.USER);
        adminWhoPlays = fixture.person("secrets-admin-player", Role.ADMIN);
        adminFromOutside = fixture.person("secrets-admin", Role.ADMIN);
        stranger = fixture.person("secrets-stranger", Role.USER);
        kicked = fixture.person("secrets-kicked", Role.USER);

        campaign = fixture.campaign("Open campaign", gameMaster, sam, kim, adminWhoPlays);
        character = fixture.sheet("Maren", sam);
        campaign.getPlayerCharacters().add(character);
        npc = fixture.sheet(NPC, gameMaster);
        campaign.getNonPlayerCharacters().add(npc);
        silas = fixture.openPage(campaign, JournalPageKind.PERSON, "Silas");
        silas.setCharacterSheet(npc);

        JournalPage secret = hiddenPage(JournalPageKind.PERSON);
        hiddenPage(JournalPageKind.CHARACTER).setCharacterSheet(character);

        JournalPage takenBack = hiddenPage(JournalPageKind.SESSION);
        fixture.grant(takenBack, sam);
        fixture.grant(takenBack, kicked);

        JournalPage forNobody = hiddenPage(JournalPageKind.PLACE);
        forNobody.setAudience(JournalAudienceKind.SOME);

        JournalPage forTheKicked = hiddenPage(JournalPageKind.QUEST);
        forTheKicked.setAudience(JournalAudienceKind.SOME);
        fixture.grant(forTheKicked, kicked);

        Campaign elsewhere = fixture.campaign("Another campaign", stranger);
        JournalPage foreign = fixture.openPage(elsewhere, JournalPageKind.OTHER, MARKER);
        foreignIds.add(foreign.getId());
        foreignIds.add(asLine(fixture.part(foreign, JournalAudienceKind.ALL, null, MARKER)).getId());
        hiddenFromAll.addAll(foreignIds);

        pageForSam = fixture.pageFor(campaign, JournalPageKind.HISTORY, SAM_ONLY, sam);
        pageForSam.setSummary(SAM_ONLY);
        onlyForSam.add(pageForSam.getId());

        harbor = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
        harbor.setSummary("Busy [day](page:%s) and night".formatted(secret.getId()));
        fillWithSecrets(harbor, List.of(secret, takenBack, foreign));
        fixture.part(harbor, JournalAudienceKind.ALL, null, linksInEverySpelling(pageForSam.getId(), SAM_ONLY));
        partForSam = fixture.partFor(harbor, SAM_ONLY, SAM_ONLY, sam);
        onlyForSam.add(partForSam.getId());

        fillWithSecrets(pageForSam, List.of(secret));
        fixture.part(pageForSam, JournalAudienceKind.ALL, SAM_ONLY,
                "%s. Back to the [harbor](page:%s)".formatted(SAM_ONLY, harbor.getId()));
        fixture.part(secret, JournalAudienceKind.ALL, MARKER,
                "%s went to the [harbor](page:%s)".formatted(MARKER, harbor.getId()));
        storeSession(secret);
        storePictures(List.of(secret, takenBack), foreign);
        storeMaps(List.of(secret, takenBack, foreign));
        fixture.done();
        makeEverythingNew();
    }

    /**
     * Pictures nobody uses, on hidden pages and in hidden parts, for Sam, and of another campaign. What
     * players see names some of them where no picture is shown. Each file says what its picture is.
     */
    private void storePictures(List<JournalPage> hiddenPages, JournalPage foreign) {
        pictureForAll = pictureNamedInSecret();
        harbor.setPicture(pictureForAll);
        pictureOnPageForSam = pictureNamedInSecret();
        pageForSam.setPicture(pictureOnPageForSam);
        pictureInPartForSam = picture(campaign, SAM_ONLY);
        partForSam.setBody("%s ![x](picture:%s)".formatted(SAM_ONLY, pictureInPartForSam.getId()));
        pictureInLineForSam = picture(campaign, SAM_ONLY);
        lineForSam.setBody("%s ![x](picture:%s)".formatted(SAM_ONLY, pictureInLineForSam.getId()));
        onlyForSam.addAll(List.of(pictureOnPageForSam.getId(), pictureInPartForSam.getId(),
                pictureInLineForSam.getId()));

        pictureInText = pictureNamedInSecret();
        fixture.part(harbor, JournalAudienceKind.ALL, null, "![x](picture:%s)".formatted(pictureInText.getId()));
        pictureInLine = pictureNamedInSecret();
        asLine(fixture.part(session, JournalAudienceKind.ALL, null,
                "![x](picture:%s)".formatted(pictureInLine.getId())));
        asLine(fixture.part(session, JournalAudienceKind.GM, null,
                "![x](picture:%s)".formatted(hiddenPicture(campaign).getId())));

        String unused = hiddenPicture(campaign).getId();
        fixture.part(harbor, JournalAudienceKind.ALL, "See ![x](picture:%s) or picture:%s".formatted(unused, unused), "words");
        silas.setSummary("See picture:" + unused);
        for (JournalPage page : hiddenPages) {
            page.setPicture(hiddenPicture(campaign));
        }
        fixture.part(harbor, JournalAudienceKind.GM, null, "![x](picture:%s)".formatted(hiddenPicture(campaign).getId()));

        JournalPicture elsewhere = hiddenPicture(foreign.getCampaign());
        foreign.setPicture(elsewhere);
        foreignIds.add(elsewhere.getId());
        fixture.part(harbor, JournalAudienceKind.ALL, null,
                linksInEverySpelling(elsewhere.getId(), MARKER).replace("page", "picture"));
    }

    /**
     * A map everyone sees, with hidden pins that lead to a visible page and visible pins that lead to
     * hidden ones, and maps that are hidden, for Sam, and of another campaign, with pins for all.
     */
    private void storeMaps(List<JournalPage> hiddenPages) {
        map = fixture.openPage(campaign, JournalPageKind.MAP, "Chart");
        hiddenPin(fixture.pin(map, JournalAudienceKind.GM, MARKER, harbor));
        hiddenPin(fixture.pinFor(map, MARKER, harbor));
        hiddenPin(fixture.pinFor(map, MARKER, harbor, kicked));
        for (JournalPage hidden : hiddenPages) {
            fixture.pin(map, JournalAudienceKind.ALL, "[words](page:%s \"%s\")".formatted(hidden.getId(), MARKER), hidden);
        }
        fixture.pin(map, JournalAudienceKind.ALL, "[words](page:%s)".formatted(pageForSam.getId()), pageForSam);
        pinForSam = pinOnlyForSam(fixture.pinFor(map, SAM_ONLY, pageForSam, sam));

        hiddenPin(fixture.pin(hiddenPage(JournalPageKind.MAP), JournalAudienceKind.ALL, MARKER, harbor));
        JournalPage mapForSam = fixture.pageFor(campaign, JournalPageKind.MAP, SAM_ONLY, sam);
        onlyForSam.add(mapForSam.getId());
        pinOnlyForSam(fixture.pin(mapForSam, JournalAudienceKind.ALL, SAM_ONLY, harbor));

        JournalPage foreignMap = fixture.openPage(hiddenPages.getLast().getCampaign(), JournalPageKind.MAP, MARKER);
        hiddenFromAll.add(foreignMap.getId());
        foreignIds.add(foreignMap.getId());
        foreignIds.add(hiddenPin(fixture.pin(foreignMap, JournalAudienceKind.ALL, MARKER, foreignMap)).getId());
    }

    private JournalPin hiddenPin(JournalPin pin) {
        pin.setX(HIDDEN_PLACE);
        hiddenFromAll.add(pin.getId());
        return pin;
    }

    private JournalPin pinOnlyForSam(JournalPin pin) {
        pin.setX(PLACE_FOR_SAM);
        onlyForSam.add(pin.getId());
        return pin;
    }

    private JournalPicture hiddenPicture(Campaign owner) {
        JournalPicture picture = picture(owner, MARKER);
        hiddenFromAll.add(picture.getId());
        return picture;
    }

    private JournalPicture picture(Campaign owner, String words) {
        JournalPicture picture = fixture.picture(owner, words);
        TestPictures.store(pictureFolder, picture, words);
        return picture;
    }

    /** Players see it. What the game master calls it is not for them; its file says nothing of that. */
    private JournalPicture pictureNamedInSecret() {
        JournalPicture picture = fixture.picture(campaign, MARKER + ", the traitor");
        TestPictures.store(pictureFolder, picture, "Docks");
        return picture;
    }

    @AfterEach
    void deleteFiles() {
        allPictureIds().forEach(pictureFolder::delete);
    }

    /** A session everyone sees, in the middle of play: the harbor is on the table, a line is live. */
    private void storeSession(JournalPage secret) {
        session = fixture.openPage(campaign, JournalPageKind.SESSION, "Tonight");
        session.setSessionNumber(6);
        hiddenFromAll.add(asLine(fixture.part(session, JournalAudienceKind.GM, null, MARKER)).getId());
        hiddenFromAll.add(asLine(fixture.partFor(session, null, MARKER, kicked)).getId());
        lineForSam = asLine(fixture.partFor(session, null, SAM_ONLY, sam));
        onlyForSam.add(lineForSam.getId());
        asLine(fixture.part(session, JournalAudienceKind.ALL, null, linksInEverySpelling(secret.getId(), MARKER)));
        liveLine = asLine(fixture.part(session, JournalAudienceKind.ALL, null,
                linksInEverySpelling(pageForSam.getId(), SAM_ONLY)));
        fixture.state(campaign, session, harbor, liveLine);
        fixture.persist(new JournalShowing(session, secret, LocalDateTime.now()));
    }

    /** So that whatever somebody may see is among their news. */
    private void makeEverythingNew() {
        LocalDateTime now = LocalDateTime.now();
        for (String update : List.of("JournalPage p SET p.audienceAt", "JournalPart p SET p.audienceAt",
                "JournalGrant p SET p.grantedAt")) {
            entityManager.createQuery("UPDATE " + update + " = :now").setParameter("now", now).executeUpdate();
        }
    }

    /** A page for nobody. Everything on it is hidden with it, whatever its own audience says. */
    private JournalPage hiddenPage(JournalPageKind kind) {
        JournalPage page = fixture.page(campaign, kind, MARKER);
        page.setSummary(MARKER);
        hiddenFromAll.add(page.getId());
        hiddenFromAll.add(fixture.part(page, JournalAudienceKind.ALL, MARKER, MARKER).getId());
        JournalPart givenByName = fixture.partFor(page, MARKER, MARKER, sam, kim, kicked);
        hiddenFromAll.add(givenByName.getId());
        return page;
    }

    /** Hidden parts, and visible ones with links to hidden pages. */
    private void fillWithSecrets(JournalPage page, List<JournalPage> hiddenPages) {
        hiddenFromAll.add(fixture.part(page, JournalAudienceKind.GM, MARKER, MARKER).getId());
        hiddenFromAll.add(fixture.partFor(page, MARKER, MARKER).getId());
        hiddenFromAll.add(fixture.partFor(page, MARKER, MARKER, kicked).getId());
        for (JournalPage hidden : hiddenPages) {
            fixture.part(page, JournalAudienceKind.ALL, "See page:" + hidden.getId(),
                    linksInEverySpelling(hidden.getId(), MARKER));
        }
    }

    /**
     * Many ways to write a link, with the marker wherever a reader wouldn't see it. Each stands in a
     * paragraph of its own, so that none is dropped because of its neighbor.
     */
    private static String linksInEverySpelling(String id, String marker) {
        return """
                [words](page:ID) and [words](page:ID "MARK") and [words](page:ID 'MARK (MARK)')
                [words](page:ID (MARK)) and [words]( PAGE:ID ) and [`words`](page:ID) and `[words](page:ID)`
                [wo [rd] s](page:ID "MARK") and [wo \\] rds](page:ID "MARK") and ![words](page:ID "MARK")
                ![MARK](picture:ID "MARK") and [![MARK](picture:ID)](page:ID)

                [words](<page:ID> "MARK")

                [words]( page:ID
                "MARK" )

                [wo `]` rds](page:ID "MARK")

                [words](page:ID#a(b)c "MARK")

                [words](page:ID(MARK))

                [words](page:ID\\) "MARK")

                [words](page:ID "MARK \\" MARK")

                [words](page:ID?MARK)

                [words](page\\:ID "MARK")

                [words](page&#58;ID "MARK")

                [words](p&#97;ge&colon;ID
                'MARK')

                [words](p%61ge%3AID "MARK
                MARK")

                [words][one] and [words][two] and [three]

                [one]: page:ID "MARK"
                [two]: <page:ID>
                  'MARK'

                [three]: page:ID (MARK)

                [four]: page:ID#a(b) "MARK"

                [five]: <page:ID#a b> "MARK"

                > [six]:
                > page:ID
                > "MARK"

                <page:ID> and `page:ID` and page:ID

                <a title="MARK"
                href="page:ID">words</a>

                ```
                page:ID
                ```
                """.replace("ID", id).replace("MARK", marker);
    }

    @Test
    void noAnswerContainsASecret() throws Exception {
        SoftAssertions softly = new SoftAssertions();
        for (User visitor : visitors()) {
            for (Call call : calls()) {
                Answer answer = ask(call, visitor, null);
                softly.assertThat(answer.body() + answer.headers())
                        .as("%s for %s", call.endpoint(), visitor.getUsername())
                        .doesNotContain(secretsFor(visitor));
                softly.assertThat(answer.status()).as(call.endpoint()).isLessThan(500);
            }
        }
        softly.assertAll();
    }

    /** A stamp says something about its text, so it is only for those who may read everything. */
    @Test
    void onlyGameMastersGetStamps() throws Exception {
        List<String> stamps = new ArrayList<>(List.of("stamp"));
        for (JournalPage page : List.of(harbor, silas, pageForSam, session, map)) {
            Map<String, String> onPage = stampsIn(ask(
                    new Call(HttpMethod.GET, JOURNAL + "/gm/pages/{pageId}", campaign.getId(), page.getId()),
                    gameMaster, null).body());
            assertThat(onPage).containsKey(page.getId());
            stamps.addAll(onPage.values());
        }

        SoftAssertions softly = new SoftAssertions();
        for (User visitor : visitors()) {
            for (Call call : calls()) {
                softly.assertThat(ask(call, visitor, null).toString())
                        .as("%s for %s", call.endpoint(), visitor.getUsername()).doesNotContain(stamps);
            }
        }
        for (Call call : readerCalls()) {
            softly.assertThat(ask(call, gameMaster, sam).toString())
                    .as("%s for a game master as Sam", call.endpoint()).doesNotContain(stamps);
        }
        softly.assertAll();
    }

    @Test
    void aGameMasterWhoReadsAsAPlayerGetsThatPlayersAnswers() throws Exception {
        for (User player : List.of(sam, kim, adminWhoPlays)) {
            for (Call call : readerCalls()) {
                assertThat(ask(call, gameMaster, player))
                        .as("%s as %s", call.endpoint(), player.getUsername())
                        .isEqualTo(ask(call, player, null));
            }
        }
    }

    @Test
    void whoeverIsNotInTheCampaignIsAlwaysToldTheSame() throws Exception {
        for (User outsider : List.of(adminFromOutside, stranger, kicked)) {
            Answer unknown = ask(new Call(HttpMethod.GET, JOURNAL, 999_999_999), outsider, null);
            for (Call call : journalCalls()) {
                assertThat(ask(call, outsider, null)).as(call.endpoint()).isEqualTo(unknown);
            }
        }
    }

    @Test
    void theAddressesOfGameMastersDoNotExistForPlayers() throws Exception {
        for (User player : List.of(sam, kim, adminWhoPlays)) {
            Answer unknown = ask(new Call(HttpMethod.GET, JOURNAL, 999_999_999), player, null);
            for (Call call : gameMasterCalls()) {
                assertThat(ask(call, player, null))
                        .as("%s for %s", call.endpoint(), player.getUsername())
                        .isEqualTo(unknown);
            }
        }
    }

    /** One campaign's game master is nobody in another one, also with an ID from there. */
    @Test
    void aGameMasterReachesNothingOfAnotherCampaign() throws Exception {
        Answer unknown = ask(new Call(HttpMethod.GET, JOURNAL + "/gm/pages/{pageId}", campaign.getId(), UNKNOWN_ID), gameMaster, null);
        for (Call call : gameMasterCalls()) {
            if (foreignIds.stream().anyMatch(id -> List.of(call.variables()).contains(id)
                    || call.body() != null && call.body().contains(id))) {
                assertThat(ask(call, gameMaster, null)).as(call.endpoint()).isEqualTo(unknown);
            }
        }
    }

    @Test
    void aHiddenPageLooksLikeOneThatDoesNotExist() throws Exception {
        Answer unknown = ask(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), UNKNOWN_ID),
                kim, null);
        assertThat(unknown.status()).isEqualTo(404);
        Set<String> visible = Set.of(harbor.getId(), silas.getId(), session.getId(), map.getId());
        for (String pageId : allPageIds()) {
            Answer answer = ask(
                    new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), pageId), kim, null);
            if (visible.contains(pageId)) {
                assertThat(answer.status()).isEqualTo(200);
            } else {
                assertThat(answer).isEqualTo(unknown);
            }
        }
    }

    /** Also for a browser that kept it from the time when the player saw it. */
    @Test
    void aHiddenPictureLooksLikeOneThatDoesNotExist() throws Exception {
        for (String size : List.of("", "?size=small")) {
            Answer unknown = ask(new Call(HttpMethod.GET, JOURNAL + "/pictures/{id}" + size, campaign.getId(), UNKNOWN_ID),
                    kim, null);
            assertThat(unknown.status()).isEqualTo(404);
            for (String pictureId : allPictureIds()) {
                for (User player : List.of(sam, kim, adminWhoPlays)) {
                    boolean isVisible = List.of(pictureForAll.getId(), pictureInText.getId(), pictureInLine.getId())
                                    .contains(pictureId)
                            || player == sam && onlyForSam.contains(pictureId);
                    Call call = new Call(HttpMethod.GET, JOURNAL + "/pictures/{id}" + size, campaign.getId(), pictureId);
                    String tag = "\"%s%s\"".formatted(pictureId, size.isEmpty() ? "" : "-small");

                    Answer answer = ask(call, player, null);
                    Answer answerForKeptOne = ask(call, player, null, tag);

                    if (isVisible) {
                        assertThat(answer.status()).isEqualTo(200);
                        assertThat(answerForKeptOne.status()).isEqualTo(304);
                    } else {
                        assertThat(answer).isEqualTo(unknown);
                        assertThat(answerForKeptOne).isEqualTo(unknown);
                    }
                }
            }
        }
    }

    /** Not by an entry, a count or an order: the list has the pictures of the texts that go out, no others. */
    @Test
    void thePicturesListedWithTextsAreThoseShownInThem() throws Exception {
        Call harborPage = new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), harbor.getId());
        Call sessionPage = new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), session.getId());
        Call table = new Call(HttpMethod.GET, JOURNAL + "/table", campaign.getId());

        assertThat(pictureIds(ask(harborPage, kim, null), "$.pictures")).containsExactly(pictureInText.getId());
        assertThat(pictureIds(ask(harborPage, sam, null), "$.pictures"))
                .containsExactly(pictureInPartForSam.getId(), pictureInText.getId());
        assertThat(pictureIds(ask(sessionPage, kim, null), "$.pictures")).containsExactly(pictureInLine.getId());
        assertThat(pictureIds(ask(sessionPage, sam, null), "$.pictures"))
                .containsExactlyInAnyOrder(pictureInLineForSam.getId(), pictureInLine.getId());
        for (User player : List.of(sam, kim)) {
            assertThat(pictureIds(ask(table, player, null), "$.page.pictures")).containsExactly(pictureInText.getId());
            assertThat(pictureIds(ask(table, player, null), "$.pictures")).containsExactly(pictureInLine.getId());
        }
    }

    @Test
    void noPlayerLearnsWhichNpcAPageIsAbout() throws Exception {
        for (Call call : journalCalls()) {
            assertThat(ask(call, adminWhoPlays, null).body()).as(call.endpoint()).doesNotContain(NPC);
        }
        Answer page = ask(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), silas.getId()),
                sam, null);
        assertThat(page.body()).contains("Silas").doesNotContain("character", "sheet");
    }

    @Test
    void samSeesWhatIsForSam() throws Exception {
        Answer answer = ask(
                new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), harbor.getId()), sam, null);

        assertThat(answer.body()).contains(SAM_ONLY, pageForSam.getId(), partForSam.getId());
        assertThat(ask(new Call(HttpMethod.GET, JOURNAL, campaign.getId()), sam, null).body())
                .contains("\"news\":[{").contains(pageForSam.getId());
        assertThat(ask(new Call(HttpMethod.GET, JOURNAL + "/search?q=" + SAM_ONLY, campaign.getId()), sam, null).body())
                .contains(pageForSam.getId(), partForSam.getId(), lineForSam.getId(), pictureOnPageForSam.getId());
        assertThat(ask(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), session.getId()), sam, null)
                .body()).contains(lineForSam.getId(), liveLine.getId());
        assertThat(ask(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), map.getId()), sam, null)
                .body()).contains(pinForSam.getId(), String.valueOf(PLACE_FOR_SAM), pageForSam.getId());
    }

    /** The map itself is no secret, so its ID can't be among those that no answer may contain. */
    @Test
    void aPageDoesNotTellOfAHiddenPinThatLeadsToIt() throws Exception {
        for (User player : List.of(sam, kim, adminWhoPlays)) {
            assertThat(ask(new Call(HttpMethod.GET, JOURNAL + "/pages/{pageId}", campaign.getId(), harbor.getId()), player, null)
                    .body()).contains("mentionedIn").doesNotContain(map.getId());
        }
    }

    @Test
    void aMapOnTheTableHasOnlyThePinsForEveryone() throws Exception {
        assertThat(ask(new Call(HttpMethod.PUT, JOURNAL + "/gm/table", campaign.getId())
                .withBody("{ \"pageId\": \"%s\" }".formatted(map.getId())), gameMaster, null).status()).isEqualTo(200);
        Call table = new Call(HttpMethod.GET, JOURNAL + "/table", campaign.getId());
        Answer forKim = ask(table, kim, null);

        assertThat(JsonPath.<List<Object>>read(forKim.body(), "$.page.pins")).hasSize(4);
        assertThat(forKim.body()).doesNotContain(secretsFor(kim)).doesNotContain("\"link\"");
        assertThat(ask(table, sam, null)).isEqualTo(forKim);
        noAnswerContainsASecret();
    }

    /** What is for Sam alone isn't on the table, not even when Sam looks. */
    @Test
    void theTableIsTheSameForEveryone() throws Exception {
        Call table = new Call(HttpMethod.GET, JOURNAL + "/table", campaign.getId());
        Answer forKim = ask(table, kim, null);

        assertThat(forKim.body()).contains(harbor.getId(), liveLine.getId()).doesNotContain(SAM_ONLY, MARKER);
        assertThat(ask(table, sam, null)).isEqualTo(forKim);
        assertThat(ask(table, adminWhoPlays, null)).isEqualTo(forKim);
    }

    /** Outside the journal, moderators and above see it like everything else that game masters see. */
    @Test
    void nobodyLearnsOfTheFearUntilItIsShared() throws Exception {
        for (User player : List.of(sam, kim)) {
            for (Call call : calls()) {
                assertThat(ask(call, player, null).body()).as(call.endpoint()).doesNotContainIgnoringCase("fear");
            }
        }
        for (Call call : journalCalls()) {
            assertThat(ask(call, adminWhoPlays, null).body()).as(call.endpoint()).doesNotContainIgnoringCase("fear");
        }
    }

    /** What is hidden can change as it likes: the answers that are asked for all the time stay the same. */
    @Test
    void aHiddenLineChangesNothingForTheOthers() throws Exception {
        List<Answer> before = whatKimWatches();

        Answer line = ask(new Call(HttpMethod.POST, JOURNAL + "/gm/lines", campaign.getId())
                .withBody("{ \"text\": \"%s\", \"audience\": { \"kind\": \"GM\" } }".formatted(MARKER)), gameMaster, null);
        assertThat(line.status()).isEqualTo(201);
        String lineId = JsonPath.read(line.body(), "$.line.id");
        assertThat(ask(new Call(HttpMethod.PUT, JOURNAL + "/gm/audience", campaign.getId())
                .withBody("""
                        { "type": "PART", "id": "%s", "audience": { "kind": "SOME", "userIds": [%d] }, "openPage": true }
                        """.formatted(lineId, sam.getId())), gameMaster, null).status()).isEqualTo(200);

        assertThat(whatKimWatches()).isEqualTo(before);
    }

    @Test
    void aHiddenPinChangesNothingForTheOthers() throws Exception {
        List<Answer> before = whatKimWatches();

        Answer pin = ask(new Call(HttpMethod.POST, JOURNAL + "/gm/pages/{mapId}/pins", campaign.getId(), map.getId())
                .withBody("{ \"x\": 0, \"y\": 0, \"label\": \"%s\", \"linkPageId\": \"%s\" }"
                        .formatted(MARKER, harbor.getId())), gameMaster, null);
        assertThat(pin.status()).isEqualTo(201);
        String pinId = JsonPath.read(pin.body(), "$.id");
        assertThat(ask(new Call(HttpMethod.PUT, JOURNAL + "/gm/audience", campaign.getId())
                .withBody("""
                        { "type": "PIN", "id": "%s", "audience": { "kind": "SOME", "userIds": [%d] } }
                        """.formatted(pinId, sam.getId())), gameMaster, null).status()).isEqualTo(200);

        assertThat(whatKimWatches()).isEqualTo(before);
    }

    private List<Answer> whatKimWatches() throws Exception {
        List<Answer> answers = new ArrayList<>();
        for (String address : List.of("", "/status", "/table", "/pages/" + session.getId(), "/pages/" + map.getId(),
                "/pages/" + harbor.getId())) {
            answers.add(ask(new Call(HttpMethod.GET, JOURNAL + address, campaign.getId()), kim, null));
        }
        return answers;
    }

    /**
     * Two methods with the same address, told apart by a parameter or a content type, are listed
     * twice and fail too: each needs a call of its own.
     */
    @Test
    void everyEndpointOfTheJournalIsCalled() {
        List<String> declared = applicationContext.getBeansOfType(RequestMappingHandlerMapping.class).values().stream()
                .flatMap(mapping -> mapping.getHandlerMethods().entrySet().stream())
                .flatMap(entry -> journalEndpoints(entry.getKey(), entry.getValue()))
                .toList();

        assertThat(declared)
                .as("every endpoint of the journal has to be in journalCalls()")
                .containsExactlyInAnyOrderElementsOf(journalCalls().stream().map(Call::endpoint).collect(toSet()));
        assertThat(applicationContext.getBeansOfType(RouterFunction.class))
                .as("addresses that are declared without a controller aren't checked here")
                .isEmpty();
    }

    /** The endpoints of a handler that belongs to the journal by its class, its package or its address. */
    private static Stream<String> journalEndpoints(RequestMappingInfo mapping, HandlerMethod handler) {
        boolean isInJournalClass = handler.getBeanType().getName().toLowerCase(Locale.ROOT).contains("journal");
        List<String> methods = mapping.getMethodsCondition().getMethods().isEmpty()
                ? List.of("ANY METHOD")
                : mapping.getMethodsCondition().getMethods().stream().map(Enum::name).toList();
        return mapping.getPatternValues().stream()
                .filter(pattern -> isInJournalClass || pattern.toLowerCase(Locale.ROOT).contains("journal"))
                .flatMap(pattern -> methods.stream().map(method -> method + " " + pattern));
    }

    /** The search over all content only knows entities with this annotation. */
    @Test
    void theSearchOverAllContentDoesNotKnowTheJournal() {
        assertThat(entityManager.getMetamodel().getEntities())
                .filteredOn(entity -> entity.getName().startsWith("Journal"))
                .isNotEmpty()
                .allSatisfy(entity -> assertThat(entity.getJavaType().isAnnotationPresent(SearchIndexed.class))
                        .isFalse());
    }

    private List<User> visitors() {
        return List.of(sam, kim, adminWhoPlays, adminFromOutside, stranger, kicked);
    }

    private List<String> secretsFor(User visitor) {
        List<String> secrets = new ArrayList<>(hiddenFromAll);
        secrets.add(MARKER);
        secrets.add(String.valueOf(HIDDEN_PLACE));
        if (visitor.getRole() == Role.USER) {
            secrets.add(NPC);
        }
        if (visitor != sam) {
            secrets.addAll(onlyForSam);
            secrets.add(SAM_ONLY);
            secrets.add(String.valueOf(PLACE_FOR_SAM));
        }
        return secrets;
    }

    private static List<String> pictureIds(Answer answer, String list) {
        return JsonPath.read(answer.body(), list + "[*].id");
    }

    private Answer ask(Call call, User visitor, User asPlayer) throws Exception {
        return ask(call, visitor, asPlayer, null);
    }

    private Answer ask(Call call, User visitor, User asPlayer, String keptTag) throws Exception {
        AbstractMockHttpServletRequestBuilder<?> request = call.files().isEmpty()
                ? request(call.method(), call.pattern(), call.variables())
                : upload(call);
        request.with(signedInAs(visitor));
        if (keptTag != null) {
            request.header(HttpHeaders.IF_NONE_MATCH, keptTag);
        }
        if (call.body() != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(call.body());
        }
        if (asPlayer != null) {
            request.param("as", asPlayer.getId().toString());
        }
        entityManager.clear();
        var result = mockMvc.perform(request).andReturn();
        MockHttpServletResponse response = result.getResponse();
        String headers = response.getHeaderNames().stream()
                .map(name -> name + ": " + response.getHeaders(name))
                .sorted()
                .toList()
                .toString();
        // An error repeats the address that was asked for, and says when.
        String body = response.getContentAsString()
                .replace(result.getRequest().getRequestURI(), "")
                .replaceAll("\"timestamp\":\"[^\"]*\"", "");
        return new Answer(response.getStatus(), body, headers);
    }

    private static MockMultipartHttpServletRequestBuilder upload(Call call) {
        MockMultipartHttpServletRequestBuilder request = multipart(call.method(), call.pattern(), call.variables());
        call.files().forEach(request::file);
        return request;
    }
}
