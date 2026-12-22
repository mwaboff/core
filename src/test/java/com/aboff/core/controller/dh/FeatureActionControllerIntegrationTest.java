package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.security.JwtTokenProvider;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for {@link FeatureActionController}: who may use it, what an edit keeps, adds
 * and removes, and whether every error names the field it is about.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class FeatureActionControllerIntegrationTest {

    private static final String STRIKE = """
            {"actionType": "ACTIVE", "label": "Strike", "resetCadence": "LONG_REST", "usesMax": 1,
             "trigger": "Example trigger.", "expiresOn": "Example ending.", "endsOn": "LONG_REST",
             "notes": "Example notes.", "synergyGate": {"domain": "clockwork", "minCount": 4},
             "steps": [
               {"stepType": "ROLL", "rendersChip": true, "roller": "SELF", "rollType": "SPELLCAST",
                "text": "Example roll."},
               {"stepType": "DAMAGE", "rendersChip": true, "payer": "TARGET", "roller": "SELF",
                "damage": {"diceCount": 2, "diceType": "D8", "damageType": "MAGIC"}}]}
            """;

    private static final String GUARD = """
            {"actionType": "TOGGLE", "steps": [
               {"stepType": "MODIFY_STAT", "rendersChip": false, "payer": "SELF",
                "modifier": {"target": "EVASION", "operation": "ADD", "valueSource": "HALF_AGILITY"}}]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private FeatureActionRepository featureActionRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @PersistenceContext
    private EntityManager entityManager;

    private String adminToken;
    private String ownerToken;
    private String moderatorToken;
    private Expansion expansion;
    private Long featureId;

    @BeforeEach
    void setUp() {
        adminToken = tokenFor("actions-admin", Role.ADMIN);
        ownerToken = tokenFor("actions-owner", Role.OWNER);
        moderatorToken = tokenFor("actions-moderator", Role.MODERATOR);

        expansion = expansionRepository.save(
                Expansion.builder().name("Actions Test Book").isPublished(true).build());
        domainRepository.save(Domain.builder().name("Clockwork").expansion(expansion).isOfficial(true).build());
        featureId = createFeature(FeatureType.DOMAIN).getId();
    }

    // ==================== access ====================

    @Test
    void getAndUpdate_AsAdminOrOwner_ArePermitted() throws Exception {
        for (String token : List.of(adminToken, ownerToken)) {
            getActions(token, featureId).andExpect(status().isOk());
            putActions(token, featureId, body(GUARD)).andExpect(status().isOk());
        }
    }

    @Test
    void getAndUpdate_AsModerator_AreForbidden() throws Exception {
        getActions(moderatorToken, featureId).andExpect(status().isForbidden());
        putActions(moderatorToken, featureId, body(GUARD)).andExpect(status().isForbidden());
    }

    @Test
    void getAndUpdate_Unauthenticated_AreUnauthorized() throws Exception {
        mockMvc.perform(get(path(featureId))).andExpect(status().isUnauthorized());
        mockMvc.perform(put(path(featureId)).contentType(MediaType.APPLICATION_JSON).content(body(GUARD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getAndUpdate_MissingOrDeletedFeature_AreNotFound() throws Exception {
        Feature deleted = createFeature(FeatureType.DOMAIN);
        deleted.softDelete();
        featureRepository.saveAndFlush(deleted);

        for (Long id : List.of(999999L, deleted.getId())) {
            getActions(adminToken, id).andExpect(status().isNotFound());
            putActions(adminToken, id, body(GUARD)).andExpect(status().isNotFound());
        }
    }

    // ==================== editing ====================

    @Test
    void update_ReturnsWhatGetReturns_WithAdminFieldsAndIds() throws Exception {
        String saved = save(STRIKE, GUARD);

        getActions(adminToken, featureId)
                .andExpect(status().isOk())
                .andExpect(content().string(saved))
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[0].id").isNumber())
                .andExpect(jsonPath("$.actions[0].trigger").value("Example trigger."))
                .andExpect(jsonPath("$.actions[0].expiresOn").value("Example ending."))
                .andExpect(jsonPath("$.actions[0].notes").value("Example notes."))
                .andExpect(jsonPath("$.actions[0].synergyGate.domain").value("Clockwork"))
                .andExpect(jsonPath("$.actions[0].steps[0].id").isNumber())
                .andExpect(jsonPath("$.actions[0].steps[0].text").value("Example roll."));
    }

    @Test
    void update_WithTheResponseUnchanged_ChangesNothingButStepIds() throws Exception {
        String saved = save(STRIKE, GUARD);

        String savedAgain = putActions(adminToken, featureId, saved)
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(withoutStepIds(savedAgain)).isEqualTo(withoutStepIds(saved));
        assertThat(featureActionRepository.count()).isEqualTo(2);
    }

    @Test
    void update_AddsEditsReordersAndRemovesInOneRequest() throws Exception {
        save(STRIKE, GUARD);
        Long strikeId = actions().get(0).getId();
        Long guardId = actions().get(1).getId();

        save(GUARD.replace("TOGGLE", "REACTION"), withId(guardId, GUARD.replace("HALF_AGILITY", "PROFICIENCY")));

        List<FeatureAction> actions = actions();
        assertThat(actions).hasSize(2);
        assertThat(actions.get(0).getId()).isNotIn(strikeId, guardId);
        assertThat(actions.get(1).getId()).isEqualTo(guardId);
        assertThat(actions.get(1).getSteps().get(0).getModifierValueSource().name()).isEqualTo("PROFICIENCY");
        assertThat(featureActionRepository.findById(strikeId)).isEmpty();
    }

    @Test
    void update_EmptyList_RemovesEveryAction() throws Exception {
        save(STRIKE, GUARD);

        putActions(adminToken, featureId, body())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actions").isEmpty());

        assertThat(featureActionRepository.count()).isZero();
    }

    @Test
    void updateFeature_ChangingTheType_IsOnlyPossibleWithoutActions() throws Exception {
        save(STRIKE);

        updateFeatureType(FeatureType.DOMAIN).andExpect(status().isOk());
        updateFeatureType(FeatureType.CLASS)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.featureType").value(
                        "featureType must stay DOMAIN while the feature has actions; remove its actions first"));
        assertThat(actions()).hasSize(1);

        save();
        updateFeatureType(FeatureType.CLASS).andExpect(status().isOk());
    }

    // ==================== errors ====================

    @Test
    void update_WithoutActions_IsRejectedAndRemovesNothing() throws Exception {
        save(STRIKE);

        putActions(adminToken, featureId, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.actions").value("actions is required"));

        assertThat(actions()).hasSize(1);
    }

    @Test
    void update_ActionOfAnotherFeature_IsRejectedByName() throws Exception {
        save(STRIKE);
        Long strikeId = actions().get(0).getId();
        Long otherFeatureId = createFeature(FeatureType.DOMAIN).getId();

        putActions(adminToken, otherFeatureId, body(withId(strikeId, STRIKE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Action " + strikeId + " is not on feature " + otherFeatureId + ", or is listed twice"));

        assertThat(actions()).extracting(FeatureAction::getId).containsExactly(strikeId);
    }

    @Test
    void update_FeatureThatIsNotADomainFeature_IsRejected() throws Exception {
        Long classFeatureId = createFeature(FeatureType.CLASS).getId();

        putActions(adminToken, classFeatureId, body(GUARD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Only a DOMAIN feature can have actions; feature " + classFeatureId + " is CLASS"));
    }

    @Test
    void update_UnknownDomain_NamesTheActionAndField() throws Exception {
        putActions(adminToken, featureId, body(GUARD, STRIKE.replace("clockwork", "No Such Domain")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(1)))
                .andExpect(jsonPath("$.fieldErrors['actions[1].synergyGate.domain']")
                        .value("synergyGate.domain 'No Such Domain' is not a known domain"));
    }

    @Test
    void update_DomainNamesThatDifferOnlyInCase_NeedsTheExactName() throws Exception {
        Domain lowerCase = domainRepository.save(
                Domain.builder().name("clockwork").expansion(expansion).isOfficial(false).build());

        save(STRIKE);
        assertThat(actions().get(0).getSynergyGateDomain()).isEqualTo(lowerCase);

        putActions(adminToken, featureId, body(STRIKE.replace("clockwork", "CLOCKWORK")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['actions[0].synergyGate.domain']").value(
                        "synergyGate.domain 'CLOCKWORK' matches more than one domain; use the exact name"));
    }

    @Test
    void update_BrokenPairRules_AreNamedAfterTheirFirstField() throws Exception {
        String broken = """
                {"actionType": "ACTIVE", "consumesUseOn": "SUCCESS", "endsOn": "SCENE", "steps": [
                  {"stepType": "SPEND_RESOURCE", "rendersChip": true, "resource": "HOPE", "payer": "SELF",
                   "amount": 1, "amountExpression": "example", "range": "OUT_OF_RANGE",
                   "choicePicks": 1, "choicePicksExpression": "example"},
                  {"stepType": "DAMAGE", "rendersChip": true, "payer": "TARGET", "roller": "SELF",
                   "damage": {"diceType": "D6", "diceCount": 1, "diceCountExpression": "example",
                              "modifier": 1, "modifierExpression": "example"}},
                  {"stepType": "MODIFY_STAT", "rendersChip": false, "payer": "SELF",
                   "modifier": {"target": "EVASION", "operation": "ADD"}}]}
                """;
        String brokenLimit = GUARD.replace("\"TOGGLE\"",
                "\"TOGGLE\", \"usesMax\": 1, \"usesMaxExpression\": \"example\"");
        String cadenceWithoutLimit = GUARD.replace("\"TOGGLE\"", "\"TOGGLE\", \"resetCadence\": \"SCENE\"");

        ResultActions result = putActions(adminToken, featureId, body(broken, brokenLimit, cadenceWithoutLimit))
                .andExpect(status().isBadRequest());

        for (String name : List.of(
                "actions[0].consumesUseOnCapped", "actions[0].endsOnAllowed",
                "actions[0].steps[0].amountExclusive", "actions[0].steps[0].choicePicksExclusive",
                "actions[0].steps[0].rangeAllowed",
                "actions[0].steps[1].damage.diceCountExclusive", "actions[0].steps[1].damage.modifierExclusive",
                "actions[0].steps[2].modifier.valueExclusive",
                "actions[1].usesMaxExclusive", "actions[1].resetCadenceCapped",
                "actions[2].resetCadenceCapped")) {
            result.andExpect(jsonPath("$.fieldErrors['" + name + "']").isString());
        }
        result.andExpect(jsonPath("$.fieldErrors", aMapWithSize(11)));
    }

    @Test
    void update_ValueTheFieldCannotTake_IsNamedToo() throws Exception {
        Map<String, String> invalidByField = Map.of(
                "actions[1].endsOn", GUARD.replace("\"TOGGLE\"", "\"TOGGLE\", \"endsOn\": \"\""),
                "actions[1].usesMax", GUARD.replace("\"TOGGLE\"", "\"TOGGLE\", \"usesMax\": 99999999999"),
                "actions[1].steps[0].modifier.target", GUARD.replace("EVASION", "NO_SUCH_STAT"));

        for (Map.Entry<String, String> invalid : invalidByField.entrySet()) {
            putActions(adminToken, featureId, body(GUARD, invalid.getValue()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors['" + invalid.getKey() + "']")
                            .value("missing or not a valid value"));
        }
        for (String unreadable : List.of("", "not json")) {
            putActions(adminToken, featureId, unreadable)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.body").value("missing or not a valid value"));
        }
    }

    @Test
    void update_NullOrBlankWhereAValueIsNeeded_IsNamedToo() throws Exception {
        String blankText = """
                {"actionType": "PASSIVE", "steps": [
                  {"stepType": "NARRATIVE", "rendersChip": false, "text": " "}, null]}
                """;

        putActions(adminToken, featureId, body("null", blankText))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['actions[0]']").value("must not be null"))
                .andExpect(jsonPath("$.fieldErrors['actions[1].steps[0].text']")
                        .value("text is required on a NARRATIVE step"))
                .andExpect(jsonPath("$.fieldErrors['actions[1].steps[1]']").value("must not be null"));
    }

    // ==================== helpers ====================

    private ResultActions getActions(String token, Long id) throws Exception {
        return mockMvc.perform(get(path(id)).cookie(new Cookie("AUTH_TOKEN", token)));
    }

    private ResultActions putActions(String token, Long id, String body) throws Exception {
        return perform(put(path(id)), token, body);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, String token, String body)
            throws Exception {
        ResultActions result = mockMvc.perform(request
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .cookie(new Cookie("AUTH_TOKEN", token)));
        // The test's session outlives the request; without this the next read would come from it.
        entityManager.flush();
        entityManager.clear();
        return result;
    }

    private ResultActions updateFeatureType(FeatureType type) throws Exception {
        return perform(put("/api/dh/features/" + featureId), adminToken, "{\"featureType\": \"" + type + "\"}");
    }

    private String save(String... actions) throws Exception {
        return putActions(adminToken, featureId, body(actions))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private List<FeatureAction> actions() {
        return featureRepository.findById(featureId).orElseThrow().getActions();
    }

    private Feature createFeature(FeatureType type) {
        return featureRepository.save(Feature.builder()
                .description("Example text.").featureType(type).isOfficial(true).build());
    }

    private static String path(Long featureId) {
        return "/api/dh/features/" + featureId + "/actions";
    }

    private static String body(String... actions) {
        return "{\"actions\": [" + String.join(",", actions) + "]}";
    }

    private static String withId(Long id, String action) {
        return action.replaceFirst("\\{", "{\"id\": " + id + ", ");
    }

    private static String withoutStepIds(String response) {
        return response.replaceAll("\"id\":\\d+,\"stepType\"", "\"stepType\"");
    }

    private String tokenFor(String username, Role role) {
        User user = userRepository.save(User.builder()
                .username(username)
                .email(username + "@example.com")
                .role(role)
                .build());
        String token = jwtTokenProvider.generateToken(user);
        activeTokenRepository.save(ActiveToken.builder()
                .userId(user.getId())
                .tokenHash(jwtTokenProvider.hashToken(token))
                .deviceInfo("Test Device")
                .ipAddress("127.0.0.1")
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(30))
                .build());
        return token;
    }
}
