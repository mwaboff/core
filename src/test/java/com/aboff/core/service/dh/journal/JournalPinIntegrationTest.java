package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPin;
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
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static com.aboff.core.service.dh.journal.JournalFixture.signedInAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the maps of a journal: their pins, and what pinging answers. Who hears a ping is tested in
 * {@link JournalStreamIntegrationTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalPinIntegrationTest {

    private static final String JOURNAL = "/api/dh/campaigns/{campaignId}/journal";
    private static final String PAGE = JOURNAL + "/pages/{pageId}";
    private static final String GM_PAGE = JOURNAL + "/gm/pages/{pageId}";
    private static final String PIN = JOURNAL + "/gm/pins/{pinId}";
    private static final String SPOT = "{ \"x\": 0.4, \"y\": 0.6 }";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EntityManager entityManager;

    private JournalFixture fixture;
    private User gameMaster;
    private User sam;
    private User kim;
    private Campaign campaign;
    private JournalPage map;
    private JournalPage inn;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("pin-gm", Role.USER);
        sam = fixture.person("pin-sam", Role.USER);
        kim = fixture.person("pin-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
        map = fixture.openPage(campaign, JournalPageKind.MAP, "Harbor");
        map.setPicture(fixture.picture(campaign, "Harbor"));
        inn = fixture.openPage(campaign, JournalPageKind.PLACE, "The Old Inn");
    }

    // ==================== setting and changing pins ====================

    @Test
    void aNewPinIsForGameMastersOnly() throws Exception {
        String pin = succeed(send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), """
                { "x": 0.41, "y": 0.63, "label": "  The inn ", "sign": "INN", "linkPageId": "%s" }""".formatted(inn.getId()))
                .andExpect(status().isCreated()));
        String pinId = JsonPath.read(pin, "$.id");
        String expected = """
                { "id": "%s", "x": 0.41, "y": 0.63, "label": "The inn", "sign": "INN",
                  "link": { "id": "%s", "kind": "PLACE", "title": "The Old Inn" }, "audience": { "kind": "GM" }, "readers": "GM" }
                """.formatted(pinId, inn.getId());

        assertThat(pinId).matches("[a-z2-9]{12}");
        send(put(PIN, campaign.getId(), pinId),
                "{ \"x\": 0.41, \"y\": 0.63, \"label\": \"The inn\", \"sign\": \"INN\", \"linkPageId\": \"%s\" }"
                        .formatted(inn.getId()))
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
        read(get(GM_PAGE, campaign.getId(), map.getId()), gameMaster)
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.pins", hasSize(1)))
                .andExpect(jsonPath("$.pins[0].label").value("The inn"));
        assertThat(pinsSeenBy(sam)).isEmpty();
        read(get(GM_PAGE, campaign.getId(), inn.getId()), gameMaster)
                .andExpect(jsonPath("$.mentionedIn[0].id").value(map.getId()));
        read(get(PAGE, campaign.getId(), inn.getId()), sam).andExpect(jsonPath("$.mentionedIn").isEmpty());
    }

    @Test
    void onlyThePlaceIsRequired() throws Exception {
        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), "{ \"x\": 0, \"y\": 1, \"label\": \" \" }")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sign").value("STAR"))
                .andExpect(jsonPath("$.label").doesNotExist())
                .andExpect(jsonPath("$.link").doesNotExist());
    }

    @Test
    void aPutReplacesEverythingButWhoThePinIsFor() throws Exception {
        JournalPin pin = fixture.pinFor(map, "The inn", inn, sam);

        send(put(PIN, campaign.getId(), pin.getId()), "{ \"x\": 0.1, \"y\": 0.2 }").andExpect(content().json("""
                { "id": "%s", "x": 0.1, "y": 0.2, "sign": "STAR", "audience": { "kind": "SOME", "userIds": [%d] },
                  "readers": "%s" }
                """.formatted(pin.getId(), sam.getId(), readersOf(pin)), JsonCompareMode.STRICT));

        read(get(PAGE, campaign.getId(), map.getId()), sam).andExpect(jsonPath("$.pins[0].x").value(0.1));
    }

    /** A pin that was given to everyone on another screen must not get a secret. */
    @Test
    void aChangeForOtherReadersIsRefused() throws Exception {
        JournalPin pin = fixture.pin(map, JournalAudienceKind.GM, "The inn", inn);
        String same = "{ \"x\": 0.5, \"y\": 0.5, \"label\": \" The inn\", \"sign\": \"INN\", \"linkPageId\": \"%s\", \"readers\": \"%s\" }";
        String secret = "{ \"x\": 0.5, \"y\": 0.5, \"label\": \"The lair\", \"readers\": \"%s\" }";
        assertThat(readersOf(pin)).isEqualTo("GM");
        give("PIN", pin.getId(), "{ \"kind\": \"ALL\" }").andExpect(status().isOk());

        send(put(PIN, campaign.getId(), pin.getId()), secret.formatted("GM"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("Readers Changed"));
        send(put(PIN, campaign.getId(), pin.getId()), same.formatted(inn.getId(), "GM"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.label").value("The inn"));

        send(put(PIN, campaign.getId(), pin.getId()), secret.formatted(readersOf(pin)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.label").value("The lair"));
    }

    @Test
    void aDeletedPinIsGone() throws Exception {
        JournalPin pin = fixture.pinFor(map, "The inn", inn, sam);

        send(delete(PIN, campaign.getId(), pin.getId())).andExpect(status().isNoContent());

        send(delete(PIN, campaign.getId(), pin.getId())).andExpect(status().isNotFound());
        assertThat(pinsSeenBy(sam)).isEmpty();
        assertThat(count("JournalGrant")).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "x          | { \"y\": 0.5 }",
            "y          | { \"x\": 0.5 }",
            "x          | { \"x\": -0.01, \"y\": 0.5 }",
            "y          | { \"x\": 0.5, \"y\": 1.01 }",
            "x          | { \"x\": \"NaN\", \"y\": 0.5 }",
            "y          | { \"x\": 0.5, \"y\": \"Infinity\" }",
            "linkPageId | { \"x\": 0.5, \"y\": 0.5, \"linkPageId\": \"zzzzzzzzzzzz\" }"
    })
    void aPinThatIsNotValidIsRefused(String field, String body) throws Exception {
        JournalPin pin = fixture.pin(map, JournalAudienceKind.GM, "The inn", null);

        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), body)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors." + field).exists());
        send(put(PIN, campaign.getId(), pin.getId()), body)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors." + field).exists());
        assertThat(count("JournalPin")).isEqualTo(1);
    }

    @Test
    void aLongLabelOrAnUnknownSignIsRefused() throws Exception {
        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()),
                "{ \"x\": 0, \"y\": 0, \"label\": \"%s\" }".formatted("a".repeat(81)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.label").exists());
        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), "{ \"x\": 0, \"y\": 0, \"sign\": \"DRAGON\" }")
                .andExpect(status().isBadRequest());
    }

    @Test
    void aPinCannotLeadIntoAnotherCampaign() throws Exception {
        JournalPage foreign = fixture.openPage(
                fixture.campaign("Beta", gameMaster), JournalPageKind.PLACE, "Elsewhere");

        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()),
                "{ \"x\": 0, \"y\": 0, \"linkPageId\": \"%s\" }".formatted(foreign.getId()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.linkPageId").exists());
    }

    @Test
    void pinsAndPingsAreForMapsOnly() throws Exception {
        send(post(GM_PAGE + "/pins", campaign.getId(), inn.getId()), SPOT).andExpect(status().isNotFound());
        send(post(PAGE + "/pings", campaign.getId(), inn.getId()), SPOT).andExpect(status().isNotFound());
    }

    @Test
    void aMapHasAtMost200Pins() throws Exception {
        for (int i = 0; i < 199; i++) {
            fixture.pin(map, JournalAudienceKind.GM, null, null);
        }
        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), SPOT).andExpect(status().isCreated());

        send(post(GM_PAGE + "/pins", campaign.getId(), map.getId()), SPOT)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.pins").exists());
    }

    @Test
    void inAnEndedCampaignPinsStayAndNothingElseHappens() throws Exception {
        JournalPin pin = fixture.pin(map, JournalAudienceKind.ALL, "The inn", null);
        JournalPage hidden = fixture.page(campaign, JournalPageKind.MAP, "Hidden");
        campaign.setEndedAt(LocalDateTime.now());

        assertThat(pinsSeenBy(sam)).containsExactly(pin.getId());
        for (MockHttpServletRequestBuilder change : List.of(
                post(GM_PAGE + "/pins", campaign.getId(), map.getId()),
                put(PIN, campaign.getId(), pin.getId()),
                delete(PIN, campaign.getId(), pin.getId()),
                post(PAGE + "/pings", campaign.getId(), map.getId()))) {
            send(change, SPOT).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("Invalid Operation"));
        }
        ping(hidden, sam).andExpect(status().isNotFound());
    }

    // ==================== what players see ====================

    @Test
    void aPlayerReadsThePinsFromTopToBottom() throws Exception {
        for (double[] place : new double[][] {{0.5, 0.9}, {0.8, 0.3}, {0.1, 0.6}, {0.2, 0.3}, {0.9, 0.1}, {0.4, 0.3}}) {
            JournalPin pin = fixture.pin(map, JournalAudienceKind.ALL, null, null);
            pin.setX(place[0]);
            pin.setY(place[1]);
        }

        String page = succeed(read(get(PAGE, campaign.getId(), map.getId()), sam));

        assertThat(JsonPath.<List<Double>>read(page, "$.pins[*].y")).containsExactly(0.1, 0.3, 0.3, 0.3, 0.6, 0.9);
        assertThat(JsonPath.<List<Double>>read(page, "$.pins[*].x")).containsExactly(0.9, 0.2, 0.4, 0.8, 0.1, 0.5);
    }

    @Test
    void aPlayerReadsThePinsForThemAndWhereTheyLead() throws Exception {
        inn.setSummary("Warm beds");
        inn.setPicture(fixture.picture(campaign, "Sign"));
        JournalPin low = fixture.pin(map, JournalAudienceKind.ALL, null, null);
        low.setY(0.9);
        JournalPin high = fixture.pinFor(map, "The inn", inn, sam);
        high.setY(0.1);

        read(get(PAGE, campaign.getId(), map.getId()), sam).andExpect(content().json("""
                { "pins": [
                    { "id": "%s", "x": 0.5, "y": 0.1, "label": "The inn", "sign": "INN", "forYou": true,
                      "link": { "id": "%s", "kind": "PLACE", "title": "The Old Inn", "summary": "Warm beds",
                                "picture": { "id": "%s", "width": 800, "height": 600 } } },
                    { "id": "%s", "x": 0.5, "y": 0.9, "sign": "INN", "forYou": false } ] }
                """.formatted(high.getId(), inn.getId(), inn.getPicture().getId(), low.getId())))
                .andExpect(jsonPath("$.pins[0].link.picture.title").doesNotExist());
        assertThat(pinsSeenBy(kim)).containsExactly(low.getId());
        read(get(PAGE, campaign.getId(), inn.getId()), sam)
                .andExpect(jsonPath("$.mentionedIn[0].id").value(map.getId())).andExpect(jsonPath("$.pins").isEmpty());
        read(get(PAGE, campaign.getId(), inn.getId()), kim).andExpect(jsonPath("$.mentionedIn").isEmpty());
    }

    @Test
    void aSearchFindsLabels() throws Exception {
        fixture.pinFor(map, "Smugglers", inn, sam);

        read(get(JOURNAL + "/search?q=smugglers", campaign.getId()), sam).andExpect(content().json("""
                [ { "pageId": "%s", "kind": "MAP", "title": "Harbor", "snippet": "Smugglers" } ]""".formatted(map.getId())))
                .andExpect(jsonPath("$[0].partId").doesNotExist());
        read(get(JOURNAL + "/search?q=smugglers", campaign.getId()), kim).andExpect(content().json("[]"));
        read(get(JOURNAL + "/gm/search?q=smugglers", campaign.getId()), gameMaster)
                .andExpect(jsonPath("$[0].audience.kind").value("SOME"));
    }

    // ==================== who a pin is for ====================

    /** Otherwise everybody who gets the map for one pin would get the others with it. */
    @Test
    void aPinThatOpensItsMapShowsNoOtherPinAndCanBeUndone() throws Exception {
        map.setAudience(JournalAudienceKind.GM);
        JournalPin shared = fixture.pin(map, JournalAudienceKind.GM, "The inn", null);
        JournalPin other = fixture.pin(map, JournalAudienceKind.ALL, "The cave", null);

        String change = succeed(give("PIN", shared.getId(), "{ \"kind\": \"ALL\" }, \"openPage\": true"));

        assertThat(pinsSeenBy(sam)).containsExactly(shared.getId());
        assertThat(JsonPath.<List<String>>read(change, "$.now[*].id"))
                .containsExactlyInAnyOrder(map.getId(), shared.getId(), other.getId());

        succeed(send(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change));
        read(get(PAGE, campaign.getId(), map.getId()), sam).andExpect(status().isNotFound());
        assertThat(entityManager.find(JournalPin.class, other.getId()).getAudience()).isEqualTo(JournalAudienceKind.ALL);
    }

    @Test
    void undoingDoesNotShowAPinThatLeadsSomewhereElseByNow() throws Exception {
        JournalPin pin = fixture.pin(map, JournalAudienceKind.ALL, "The inn", null);
        String change = succeed(give("PIN", pin.getId(), "{ \"kind\": \"GM\" }"));
        succeed(send(put(PIN, campaign.getId(), pin.getId()), "{ \"x\": 0.5, \"y\": 0.5, \"label\": \"A secret\" }"));

        send(put(JOURNAL + "/gm/audience/undo", campaign.getId()), change).andExpect(status().isConflict());
        assertThat(pinsSeenBy(sam)).isEmpty();
    }

    @Test
    void whoeverLeavesAndComesBackHasNoPinsLeft() throws Exception {
        fixture.pinFor(map, "The inn", null, sam);
        assertThat(pinsSeenBy(sam)).hasSize(1);

        succeed(read(post("/api/dh/campaigns/{id}/leave", campaign.getId()), sam));
        succeed(send(post("/api/dh/campaigns/{id}/players/{userId}", campaign.getId(), sam.getId())));

        assertThat(pinsSeenBy(sam)).isEmpty();
        assertThat(count("JournalGrant")).isZero();
    }

    // ==================== maps and pages that change or go ====================

    @Test
    void pinsStayWhenTheMapGetsAnotherPicture() throws Exception {
        JournalPin pin = fixture.pinFor(map, "The inn", inn, sam);
        String picture = fixture.picture(campaign, "Harbor at night").getId();

        succeed(send(put(GM_PAGE, campaign.getId(), map.getId()), """
                { "version": 0, "kind": "MAP", "title": "Harbor", "pictureId": "%s", "parts": [] }""".formatted(picture))
                .andExpect(jsonPath("$.change.now").isEmpty()));

        read(get(PAGE, campaign.getId(), map.getId()), sam)
                .andExpect(jsonPath("$.picture.id").value(picture))
                .andExpect(jsonPath("$.pins[0].id").value(pin.getId()))
                .andExpect(jsonPath("$.pins[0].link.id").value(inn.getId()));
    }

    @Test
    void aDeletedMapTakesItsPinsWithIt() throws Exception {
        fixture.pinFor(map, "The inn", inn, sam);

        succeed(send(delete(GM_PAGE, campaign.getId(), map.getId())));

        assertThat(count("JournalPin")).isZero();
        assertThat(count("JournalGrant")).isZero();
        read(get(PAGE, campaign.getId(), inn.getId()), sam).andExpect(jsonPath("$.mentionedIn").isEmpty());
        ping(map, sam).andExpect(status().isNotFound());
    }

    @Test
    void aPinThatLedToADeletedPageStays() throws Exception {
        JournalPin pin = fixture.pin(map, JournalAudienceKind.ALL, "The inn", inn);

        succeed(send(delete(GM_PAGE, campaign.getId(), inn.getId())));

        read(get(PAGE, campaign.getId(), map.getId()), sam)
                .andExpect(jsonPath("$.pins[0].id").value(pin.getId()))
                .andExpect(jsonPath("$.pins[0].link").doesNotExist());
        assertThat(entityManager.find(JournalPin.class, pin.getId()).getLinkPage()).isNull();
    }

    // ==================== pings ====================

    @Test
    void whoeverSeesTheMapMayPing() throws Exception {
        JournalPage forSam = fixture.pageFor(campaign, JournalPageKind.MAP, "For Sam", sam);

        for (User person : List.of(gameMaster, sam)) {
            ping(forSam, person).andExpect(status().isNoContent());
        }
        ping(forSam, kim).andExpect(status().isNotFound());
    }

    @Test
    void nobodyPingsOnAMapOfAnotherCampaign() throws Exception {
        JournalPage foreign = fixture.openPage(
                fixture.campaign("Beta", gameMaster, sam), JournalPageKind.MAP, "Elsewhere");

        for (User person : List.of(gameMaster, sam, kim)) {
            ping(foreign, person).andExpect(status().isNotFound());
        }
    }

    @Test
    void tooManyPingsAreNoError() throws Exception {
        for (int i = 0; i < 10; i++) {
            ping(map, sam).andExpect(status().isNoContent());
        }
    }

    @Test
    void aPingNeedsASpotOnTheMap() throws Exception {
        for (String body : List.of("{ \"x\": 0.5 }", "{ \"x\": 1.5, \"y\": 0.5 }", "{ \"x\": \"NaN\", \"y\": 0.5 }")) {
            send(post(PAGE + "/pings", campaign.getId(), map.getId()), body).andExpect(status().isBadRequest());
        }
    }

    // ==================== helpers ====================

    private ResultActions ping(JournalPage page, User person) throws Exception {
        return read(post(PAGE + "/pings", campaign.getId(), page.getId())
                .contentType(MediaType.APPLICATION_JSON).content(SPOT), person);
    }

    private ResultActions give(String type, String id, String audience) throws Exception {
        return send(put(JOURNAL + "/gm/audience", campaign.getId()),
                "{ \"type\": \"%s\", \"id\": \"%s\", \"audience\": %s }".formatted(type, id, audience));
    }

    private String readersOf(JournalPin pin) throws Exception {
        List<String> readers = JsonPath.read(succeed(send(get(GM_PAGE, campaign.getId(), map.getId()))),
                "$.pins[?(@.id == '%s')].readers".formatted(pin.getId()));
        return readers.getFirst();
    }

    private List<String> pinsSeenBy(User player) throws Exception {
        return JsonPath.read(succeed(read(get(PAGE, campaign.getId(), map.getId()), player)), "$.pins[*].id");
    }

    private long count(String entity) {
        return entityManager.createQuery("SELECT COUNT(e) FROM " + entity + " e", Long.class).getSingleResult();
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
