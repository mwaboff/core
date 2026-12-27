package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.PictureRefusedException;
import com.aboff.core.exception.PictureRefusedException.Reason;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static com.aboff.core.service.dh.journal.TestPictures.filesOf;
import static com.aboff.core.service.dh.journal.TestPictures.jpeg;
import static com.aboff.core.service.dh.journal.TestPictures.jpegOfSize;
import static com.aboff.core.service.dh.journal.TestPictures.large;
import static com.aboff.core.service.dh.journal.TestPictures.small;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for adding pictures, reading them and naming them in answers. Who may see one is
 * also in {@link JournalSecretsIntegrationTest}, how unused ones go in
 * {@link JournalPictureCleanupIntegrationTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalPictureIntegrationTest {

    private static final String JOURNAL = "/api/dh/campaigns/{campaignId}/journal";
    private static final String PICTURES = JOURNAL + "/gm/pictures";
    private static final String PICTURE = JOURNAL + "/pictures/{pictureId}";
    private static final int MEGABYTE = 1024 * 1024;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PictureFolder pictureFolder;

    private JournalFixture fixture;
    private User gameMaster;
    private User sam;
    private Campaign campaign;
    private final List<String> storedIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("pictures-gm", Role.USER);
        sam = fixture.person("pictures-sam", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam);
    }

    /** What a request stored goes by itself when the test's transaction ends. */
    @AfterEach
    void deleteStoredFiles() {
        storedIds.forEach(pictureFolder::delete);
    }

    // ==================== POST /gm/pictures ====================

    @Test
    void anAddedPictureCanBeReadInBothSizes() throws Exception {
        byte[] large = jpeg(640, 480);
        byte[] small = jpeg(400, 300);

        String id = idOf(add(large(large), small(small), " The harbor\r\n")
                .andExpect(status().isCreated())
                .andExpect(content().json("{ \"title\": \"The harbor\", \"width\": 640, \"height\": 480 }")));

        assertThat(filesOf(id)).containsExactly(id + "-small.jpg", id + ".jpg");
        assertThat(entityManager.find(JournalPicture.class, id).getSizeBytes()).isEqualTo(large.length + small.length);
        send(get(PICTURE, campaign.getId(), id)).andExpect(status().isOk()).andExpect(content().bytes(large));
        send(get(PICTURE + "?size=small", campaign.getId(), id)).andExpect(content().bytes(small));
    }

    @Test
    void aPictureNeedsNoTitle() throws Exception {
        add(large(jpeg(8, 8)), small(jpeg(8, 8)), null)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.title").value(""));
        add(large(jpeg(8, 8)), small(jpeg(8, 8)), "a".repeat(201))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.title").exists());
    }

    @Test
    void aFileThatIsTooLargeIsRefused() throws Exception {
        add(large(jpegOfSize(4 * MEGABYTE)), small(jpegOfSize(200 * 1024)), null).andExpect(status().isCreated());

        assertRefused(large(jpegOfSize(4 * MEGABYTE + 1)), small(jpeg(8, 8)), 413, "Picture Too Large");
        assertRefused(large(jpeg(8, 8)), small(jpegOfSize(200 * 1024 + 1)), 413, "Picture Too Large");
    }

    @Test
    void whatIsNoJpegOfSensibleSizeIsRefused() throws Exception {
        add(large(jpeg(4000, 1)), small(jpeg(1, 400)), null).andExpect(status().isCreated());

        assertRefused(large("<html>".getBytes()), small(jpeg(8, 8)), 415, "Not A Picture");
        assertRefused(large(jpeg(8, 8)), small("<html>".getBytes()), 415, "Not A Picture");
        assertRefused(large(new byte[0]), small(jpeg(8, 8)), 415, "Not A Picture");
        assertRefused(large(jpeg(4001, 1)), small(jpeg(8, 8)), 415, "Not A Picture");
        assertRefused(large(jpeg(1, 4001)), small(jpeg(8, 8)), 415, "Not A Picture");
        assertRefused(large(jpeg(8, 8)), small(jpeg(401, 1)), 415, "Not A Picture");
    }

    @Test
    void aRequestWithoutBothFilesIsRefused() throws Exception {
        send(multipart(PICTURES, campaign.getId()).file(large(jpeg(8, 8))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.small").exists());
        send(post(PICTURES, campaign.getId()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.body").exists());
    }

    @Test
    void aCampaignHasRoomFor200Megabytes() throws Exception {
        JournalPicture picture = newPicture(campaign, 200 * MEGABYTE - 1000);

        assertRefused(large(jpeg(8, 8)), small(jpeg(8, 8)), 507, "Campaign Full");

        entityManager.find(JournalPicture.class, picture.getId()).setSizeBytes(200 * MEGABYTE - 10_000);
        add(large(jpeg(8, 8)), small(jpeg(8, 8)), null).andExpect(status().isCreated());
    }

    @Test
    void aCampaignHasRoomForTwoThousandPictures() throws Exception {
        for (int i = 0; i < JournalLimits.PICTURES; i++) {
            newPicture(campaign, 1);
        }

        assertRefused(large(jpeg(8, 8)), small(jpeg(8, 8)), 507, "Campaign Full");
    }

    @Test
    void whatNobodyUsesMakesRoomInAFullCampaign() throws Exception {
        JournalPicture unused = fixture.picture(campaign, "Old");
        unused.setSizeBytes(150 * MEGABYTE);
        JournalPicture used = fixture.picture(campaign, "Old, on a page");
        used.setSizeBytes(50 * MEGABYTE);
        fixture.page(campaign, JournalPageKind.MAP, "Map").setPicture(used);

        add(large(jpeg(8, 8)), small(jpeg(8, 8)), null).andExpect(status().isCreated());

        fixture.done();
        assertThat(entityManager.find(JournalPicture.class, unused.getId())).isNull();
        assertThat(entityManager.find(JournalPicture.class, used.getId())).isNotNull();
    }

    @Test
    void theServerHasRoomForTwoGigabytes() throws Exception {
        for (int i = 0; i < 2; i++) {
            newPicture(fixture.campaign("Other " + i, gameMaster), 1024 * MEGABYTE);
        }

        assertRefused(large(jpeg(8, 8)), small(jpeg(8, 8)), 507, "Server Full");
    }

    @Test
    void aFullDiskTakesNoPictures(@Autowired JournalAccess access, @Autowired JournalVisibility visibility,
                                  @Autowired JournalPictureRepository pictures, @Autowired JournalPictureCleanup cleanup,
                                  @Autowired CampaignRepository campaigns, @Autowired AuditLogger auditLogger,
                                  @Autowired PlatformTransactionManager transactions, @Autowired Clock clock) {
        PictureFolder full = new PictureFolder(TestPictures.FOLDER.toString(), 0);
        JournalPictureService service = new JournalPictureService(
                access, visibility, pictures, cleanup, full, campaigns, auditLogger, transactions, clock);

        assertThatThrownBy(() -> service.addPicture(campaign.getId(), large(jpeg(8, 8)), small(jpeg(8, 8)), null,
                new TestingAuthenticationToken(new CustomUserDetails(gameMaster), null)))
                .isInstanceOfSatisfying(PictureRefusedException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.SERVER_FULL));
    }

    /** The test ends its transaction like a request whose commit fails. */
    @Test
    void aPictureThatIsNotStoredInTheEndLeavesNoFiles() throws Exception {
        String id = idOf(add(large(jpeg(8, 8)), small(jpeg(8, 8)), null));
        assertThat(filesOf(id)).hasSize(2);

        TestTransaction.end();

        assertThat(filesOf(id)).isEmpty();
    }

    // ==================== PUT /gm/pictures/{pictureId} ====================

    @Test
    void theTitleCanBeChangedAndEmptied() throws Exception {
        JournalPicture picture = fixture.picture(campaign, "Old");

        rename(picture, "\" The harbor \"").andExpect(status().isOk()).andExpect(content().json("""
                { "id": "%s", "title": "The harbor", "width": 800, "height": 600 }
                """.formatted(picture.getId()), JsonCompareMode.STRICT));
        rename(picture, "\"\"").andExpect(jsonPath("$.title").value(""));
        rename(picture, "null").andExpect(status().isBadRequest());
        rename(picture, "\"%s\"".formatted("a".repeat(201))).andExpect(status().isBadRequest());
    }

    @Test
    void anEndedCampaignKeepsItsPicturesAsTheyAre() throws Exception {
        JournalPicture picture = storedPicture("Harbor");
        campaign.endCampaign();

        send(get(PICTURE, campaign.getId(), picture.getId())).andExpect(status().isOk());
        rename(picture, "\"New\"").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid Operation"));
        assertRefused(large(jpeg(8, 8)), small(jpeg(8, 8)), 400, "Invalid Operation");
    }

    // ==================== GET /pictures/{pictureId} ====================

    @Test
    void theBrowserKeepsAPictureButAsksEachTime() throws Exception {
        JournalPicture picture = storedPicture("Harbor");
        for (String size : List.of("", "-small")) {
            String address = PICTURE + (size.isEmpty() ? "" : "?size=small");
            String tag = "\"" + picture.getId() + size + "\"";

            send(get(address, campaign.getId(), picture.getId()))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                    .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
                    .andExpect(header().doesNotExist(HttpHeaders.PRAGMA))
                    .andExpect(header().doesNotExist(HttpHeaders.EXPIRES))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string(HttpHeaders.ETAG, tag));
            send(get(address, campaign.getId(), picture.getId()).header(HttpHeaders.IF_NONE_MATCH, tag))
                    .andExpect(status().isNotModified())
                    .andExpect(header().stringValues(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
                    .andExpect(content().bytes(new byte[0]));
        }
    }

    /** On a page, in a text and in a line, for as long as Sam sees that. */
    @Test
    void aPlayerSeesAPictureAsLongAsSomethingShowsIt() throws Exception {
        JournalPicture picture = storedPicture("Harbor");
        String text = "![x](picture:%s)".formatted(picture.getId());
        assertSamSees(picture, false);

        JournalPage page = fixture.openPage(campaign, JournalPageKind.PLACE, "Harbor");
        page.setPicture(picture);
        assertSamSees(picture, true);
        setAudience(page, JournalAudienceKind.GM);
        assertSamSees(picture, false);

        JournalPage other = fixture.pageFor(campaign, JournalPageKind.OTHER, "Letter", sam);
        String partId = fixture.partFor(other, null, text, sam).getId();
        assertSamSees(picture, true);
        entityManager.createQuery("DELETE FROM JournalGrant g WHERE g.part.id = :id").setParameter("id", partId).executeUpdate();
        assertSamSees(picture, false);

        JournalPage session = fixture.openPage(campaign, JournalPageKind.SESSION, "Tonight");
        JournalFixture.asLine(fixture.part(session, JournalAudienceKind.ALL, null, text));
        assertSamSees(picture, true);
        send(delete(JOURNAL + "/gm/pages/{pageId}", campaign.getId(), session.getId())).andExpect(status().isNoContent());
        assertSamSees(picture, false);
    }

    @Test
    void aPictureOfAnotherCampaignIsNotFoundHere() throws Exception {
        Campaign other = fixture.campaign("Beta", gameMaster, sam);
        JournalPicture elsewhere = fixture.picture(other, "Elsewhere");
        TestPictures.store(pictureFolder, elsewhere, "Elsewhere");
        storedIds.add(elsewhere.getId());
        fixture.openPage(other, JournalPageKind.MAP, "Map").setPicture(elsewhere);
        fixture.part(fixture.openPage(campaign, JournalPageKind.OTHER, "Page"), JournalAudienceKind.ALL, null,
                "![x](picture:%s)".formatted(elsewhere.getId()));

        for (User person : List.of(gameMaster, sam)) {
            perform(get(PICTURE, campaign.getId(), elsewhere.getId()), person).andExpect(status().isNotFound());
            perform(get(PICTURE, other.getId(), elsewhere.getId()), person).andExpect(status().isOk());
        }
    }

    @Test
    void aPictureWithoutItsFileIsNotFound() throws Exception {
        JournalPicture picture = fixture.picture(campaign, "Lost");

        send(get(PICTURE, campaign.getId(), picture.getId())).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Not found"));
    }

    // ==================== in the other answers ====================

    @Test
    void whereverAPageIsNamedItsPictureIsTooAndOnlyGameMastersGetItsTitle() throws Exception {
        JournalPicture picture = fixture.picture(campaign, "The harbor");
        JournalPage session = fixture.openPage(campaign, JournalPageKind.SESSION, "The flood");
        session.setSessionNumber(5);
        session.setPicture(picture);
        session.setAudienceAt(LocalDateTime.now());
        fixture.state(campaign, null, session, null);
        String forReaders = """
                { "id": "%s", "width": 800, "height": 600 }""".formatted(picture.getId());
        String forGameMasters = """
                { "id": "%s", "title": "The harbor", "width": 800, "height": 600 }""".formatted(picture.getId());

        String start = body(perform(get(JOURNAL, campaign.getId()), sam));
        for (String place : List.of("pages[0]", "news[0]", "lastTime", "table")) {
            assertPicture(start, place, forReaders);
        }
        assertPicture(body(perform(get(JOURNAL + "/pages/{id}", campaign.getId(), session.getId()), sam)), null, forReaders);
        assertPicture(body(perform(get(JOURNAL + "/table", campaign.getId()), sam)), "page", forReaders);
        assertPicture(body(perform(get(JOURNAL + "/status", campaign.getId()), sam)), "table", forReaders);
        assertPicture(body(perform(get(JOURNAL + "/search?q=flood", campaign.getId()), sam)), "[0]", forReaders);
        assertPicture(body(send(get(JOURNAL + "/gm", campaign.getId()))), "pages[0]", forGameMasters);
        assertPicture(body(send(get(JOURNAL + "/gm/pages/{id}", campaign.getId(), session.getId()))), null, forGameMasters);
        assertPicture(body(send(get(JOURNAL + "/gm/search?q=flood", campaign.getId()))), "[0]", forGameMasters);
    }

    /** So that a browser can make room for each before it has loaded it. */
    @Test
    void theAnswersWithATextSayHowLargeItsPicturesAre() throws Exception {
        String id = fixture.picture(campaign, "The harbor").getId();
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        fixture.part(page, JournalAudienceKind.ALL, null,
                "![x](picture:%s) ![y](picture:%s) ![z](picture:goneqqqqqqqq)".formatted(id, id));
        String expected = """
                [ { "id": "%s", "width": 800, "height": 600 } ]""".formatted(id);

        for (String answer : List.of(
                body(perform(get(JOURNAL + "/pages/{id}", campaign.getId(), page.getId()), sam)),
                body(send(get(JOURNAL + "/gm/pages/{id}", campaign.getId(), page.getId()))))) {
            assertThat(JsonPath.<Object>read(answer, "$.pictures")).isEqualTo(JsonPath.read(expected, "$"));
        }
    }

    /** Otherwise "Undo" could give back a page that got a secret map in the meantime. */
    @Test
    void hidingAPageCannotBeUndoneOnceItHasAnotherPicture() throws Exception {
        JournalPage page = fixture.openPage(campaign, JournalPageKind.OTHER, "Page");
        String change = body(send(put(JOURNAL + "/gm/audience", campaign.getId()), """
                { "type": "PAGE", "id": "%s", "audience": { "kind": "GM" } }""".formatted(page.getId())));
        send(put(JOURNAL + "/gm/pages/{id}", campaign.getId(), page.getId()), """
                { "version": 0, "kind": "OTHER", "title": "Page", "pictureId": "%s", "parts": [] }"""
                .formatted(fixture.picture(campaign, "Secret").getId())).andExpect(status().isOk());

        send(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change).andExpect(status().isConflict());
    }

    // ==================== helpers ====================

    private JournalPicture storedPicture(String title) {
        JournalPicture picture = fixture.picture(campaign, title);
        TestPictures.store(pictureFolder, picture, title);
        storedIds.add(picture.getId());
        return picture;
    }

    /** One that nothing uses, but too new to be deleted. */
    private JournalPicture newPicture(Campaign owner, int bytes) {
        return fixture.persist(JournalPicture.builder().campaign(owner).title("").width(8).height(8)
                .sizeBytes(bytes).createdAt(LocalDateTime.now()).build());
    }

    private void setAudience(JournalPage page, JournalAudienceKind kind) throws Exception {
        send(put(JOURNAL + "/gm/audience", campaign.getId()), """
                { "type": "PAGE", "id": "%s", "audience": { "kind": "%s" } }""".formatted(page.getId(), kind))
                .andExpect(status().isOk());
    }

    /** Both files, asked for anew and as a browser asks that has them already. */
    private void assertSamSees(JournalPicture picture, boolean isVisible) throws Exception {
        for (String size : List.of("", "-small")) {
            String address = PICTURE + (size.isEmpty() ? "" : "?size=small");
            perform(get(address, campaign.getId(), picture.getId()), sam)
                    .andExpect(status().is(isVisible ? 200 : 404));
            perform(get(address, campaign.getId(), picture.getId())
                    .header(HttpHeaders.IF_NONE_MATCH, "\"" + picture.getId() + size + "\""), sam)
                    .andExpect(status().is(isVisible ? 304 : 404));
        }
    }

    private void assertRefused(MockMultipartFile large, MockMultipartFile small, int status, String error) throws Exception {
        List<String> before = TestPictures.filesIn(TestPictures.FOLDER);
        long rows = countPictures();

        add(large, small, null).andExpect(status().is(status)).andExpect(jsonPath("$.error").value(error));

        assertThat(TestPictures.filesIn(TestPictures.FOLDER)).isEqualTo(before);
        assertThat(countPictures()).isEqualTo(rows);
    }

    private long countPictures() {
        return entityManager.createQuery("SELECT COUNT(p) FROM JournalPicture p", Long.class).getSingleResult();
    }

    private static void assertPicture(String answer, String place, String expected) {
        String path = place == null ? "$.picture" : place.startsWith("[") ? "$" + place + ".picture" : "$." + place + ".picture";
        assertThat(JsonPath.<Object>read(answer, path)).as(path).isEqualTo(JsonPath.read(expected, "$"));
    }

    private ResultActions add(MockMultipartFile large, MockMultipartFile small, String title) throws Exception {
        var request = multipart(PICTURES, campaign.getId()).file(large).file(small);
        return send(title == null ? request : request.param("title", title));
    }

    private ResultActions rename(JournalPicture picture, String title) throws Exception {
        return send(put(PICTURES + "/{pictureId}", campaign.getId(), picture.getId()), "{ \"title\": %s }".formatted(title));
    }

    private ResultActions send(AbstractMockHttpServletRequestBuilder<?> request, String body) throws Exception {
        return send(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions send(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        return perform(request, gameMaster);
    }

    private ResultActions perform(AbstractMockHttpServletRequestBuilder<?> request, User person) throws Exception {
        fixture.done();
        return mockMvc.perform(request.with(signedInAs(person)));
    }

    private static String body(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }

    private static String idOf(ResultActions answer) throws Exception {
        return JsonPath.read(body(answer), "$.id");
    }
}
