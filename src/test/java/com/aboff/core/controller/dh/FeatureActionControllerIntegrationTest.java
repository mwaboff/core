package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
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
    private ExpansionRepository expansionRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private FeatureActionRepository featureActionRepository;

    @PersistenceContext
    private EntityManager entityManager;

    private Long featureId;

    @BeforeEach
    void setUp() {
        Expansion expansion = expansionRepository.save(
                Expansion.builder().name("Actions Test Book").isPublished(true).build());
        domainRepository.save(Domain.builder().name("Clockwork").expansion(expansion).isOfficial(true).build());
        featureId = createFeature(FeatureType.DOMAIN).getId();
    }

    // ==================== access ====================

    @Test
    void getAndUpdate_AsAdminOrOwner_ArePermitted() throws Exception {
        for (Role role : List.of(Role.ADMIN, Role.OWNER)) {
            getActions(role, featureId).andExpect(status().isOk());
            putActions(role, featureId, body(GUARD)).andExpect(status().isOk());
        }
    }

    @Test
    void getAndUpdate_AsModerator_AreForbidden() throws Exception {
        getActions(Role.MODERATOR, featureId).andExpect(status().isForbidden());
        putActions(Role.MODERATOR, featureId, body(GUARD)).andExpect(status().isForbidden());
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
            getActions(Role.ADMIN, id).andExpect(status().isNotFound());
            putActions(Role.ADMIN, id, body(GUARD)).andExpect(status().isNotFound());
        }
    }

    // ==================== editing ====================

    @Test
    void update_ReturnsWhatGetReturns_WithAdminFieldsAndIds() throws Exception {
        String saved = save(STRIKE, GUARD);

        getActions(Role.ADMIN, featureId)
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

        String savedAgain = putActions(Role.ADMIN, featureId, saved)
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

        putActions(Role.ADMIN, featureId, body())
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

        putActions(Role.ADMIN, featureId, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.actions").value("actions is required"));

        assertThat(actions()).hasSize(1);
    }

    @Test
    void update_ActionOfAnotherFeature_IsRejectedByName() throws Exception {
        save(STRIKE);
        Long strikeId = actions().get(0).getId();
        Long otherFeatureId = createFeature(FeatureType.DOMAIN).getId();

        putActions(Role.ADMIN, otherFeatureId, body(withId(strikeId, STRIKE)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Action " + strikeId + " is not on feature " + otherFeatureId + ", or is listed twice"));

        assertThat(actions()).extracting(FeatureAction::getId).containsExactly(strikeId);
    }

    @Test
    void update_FeatureThatIsNotADomainFeature_IsRejected() throws Exception {
        Long classFeatureId = createFeature(FeatureType.CLASS).getId();

        putActions(Role.ADMIN, classFeatureId, body(GUARD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "Only a DOMAIN feature can have actions; feature " + classFeatureId + " is CLASS"));
    }

    @Test
    void update_UnknownDomain_NamesTheActionAndField() throws Exception {
        putActions(Role.ADMIN, featureId, body(GUARD, STRIKE.replace("clockwork", "No Such Domain")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.fieldErrors", aMapWithSize(1)))
                .andExpect(jsonPath("$.fieldErrors['actions[1].synergyGate.domain']")
                        .value("synergyGate.domain 'No Such Domain' is not a known domain"));
    }

    @Test
    void update_BrokenRules_AreNamedAfterTheirField() throws Exception {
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

        ResultActions result = putActions(Role.ADMIN, featureId, body(broken, brokenLimit, cadenceWithoutLimit, "null"))
                .andExpect(status().isBadRequest());

        for (String name : List.of(
                "actions[0].consumesUseOnCapped", "actions[0].endsOnAllowed",
                "actions[0].steps[0].amountExclusive", "actions[0].steps[0].choicePicksExclusive",
                "actions[0].steps[0].rangeAllowed",
                "actions[0].steps[1].damage.diceCountExclusive", "actions[0].steps[1].damage.modifierExclusive",
                "actions[0].steps[2].modifier.valueExclusive",
                "actions[1].usesMaxExclusive", "actions[1].resetCadenceCapped",
                "actions[2].resetCadenceCapped",
                "actions[3]")) {
            result.andExpect(jsonPath("$.fieldErrors['" + name + "']").isString());
        }
        result.andExpect(jsonPath("$.fieldErrors", aMapWithSize(12)));
    }

    // ==================== helpers ====================

    private ResultActions getActions(Role role, Long id) throws Exception {
        return mockMvc.perform(get(path(id)).with(caller(role)));
    }

    private ResultActions putActions(Role role, Long id, String body) throws Exception {
        return perform(put(path(id)), role, body);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Role role, String body)
            throws Exception {
        ResultActions result = mockMvc.perform(request
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(caller(role)));
        // The test's session outlives the request; without this the next read would come from it.
        entityManager.flush();
        entityManager.clear();
        return result;
    }

    private ResultActions updateFeatureType(FeatureType type) throws Exception {
        return perform(put("/api/dh/features/" + featureId), Role.ADMIN, "{\"featureType\": \"" + type + "\"}");
    }

    private static RequestPostProcessor caller(Role role) {
        return user(new CustomUserDetails(User.builder().id(1L).username("example").role(role).build()));
    }

    private String save(String... actions) throws Exception {
        return putActions(Role.ADMIN, featureId, body(actions))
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
}
