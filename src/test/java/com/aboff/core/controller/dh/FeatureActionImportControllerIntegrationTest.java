package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.security.JwtTokenProvider;
import com.aboff.core.service.dh.FeatureActionService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for {@link FeatureActionImportController}: who may import, what is rejected,
 * and importing then re-importing a card through the real repositories.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class FeatureActionImportControllerIntegrationTest {

    private static final String FEATURE_TEXT = "Example text.";

    private static final String STRIKE = """
            {"actionType": "ACTIVE", "label": "Strike", "resetCadence": "LONG_REST", "usesMax": 1,
             "synergyGate": {"domain": "CLOCKWORK", "minCount": 4}, "notes": "Example notes.",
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
    private DomainCardRepository domainCardRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private FeatureActionRepository featureActionRepository;

    @Autowired
    private FeatureActionService featureActionService;

    @Autowired
    private JsonMapper jsonMapper;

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
        adminToken = tokenFor("import-admin", Role.ADMIN);
        ownerToken = tokenFor("import-owner", Role.OWNER);
        moderatorToken = tokenFor("import-moderator", Role.MODERATOR);

        expansion = expansionRepository.save(
                Expansion.builder().name("Import Test Book").isPublished(true).build());
        Domain domain = domainRepository.save(
                Domain.builder().name("Clockwork").expansion(expansion).isOfficial(true).build());
        Feature feature = featureRepository.save(Feature.builder()
                .description(FEATURE_TEXT).featureType(FeatureType.DOMAIN).isOfficial(true).build());
        featureId = feature.getId();
        domainCardRepository.save(DomainCard.builder()
                .name("Lantern Of Glass").expansion(expansion).isOfficial(true).associatedDomain(domain)
                .level(1).recallCost(1).type(DomainCardType.SPELL).features(Set.of(feature)).build());
    }

    // ==================== access ====================

    @Test
    void importActions_AsAdminOrOwner_IsPermitted() throws Exception {
        importActions(adminToken, true, body("Lantern of Glass", STRIKE)).andExpect(status().isOk());
        importActions(ownerToken, true, body("Lantern of Glass", STRIKE)).andExpect(status().isOk());
    }

    @Test
    void importActions_AsModerator_IsForbidden() throws Exception {
        importActions(moderatorToken, true, body("Lantern of Glass", STRIKE)).andExpect(status().isForbidden());
    }

    @Test
    void importActions_Unauthenticated_IsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Lantern of Glass", STRIKE)))
                .andExpect(status().isUnauthorized());
    }

    // ==================== import and re-import ====================

    @Test
    void importActions_DryRun_WritesNothing() throws Exception {
        importActions(adminToken, true, body("Lantern of Glass", STRIKE, GUARD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value("TEST-01"))
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.actionsAdded").value(2));

        assertThat(featureActionRepository.count()).isZero();
    }

    @Test
    void importActions_ThenReadFeature_ReturnsPublicFieldsOnly() throws Exception {
        importOnce(body("Lantern of Glass", STRIKE, GUARD), 0, 2, 0);

        mockMvc.perform(get("/api/dh/features/" + featureId)
                        .param("expand", "actions")
                        .cookie(new Cookie("AUTH_TOKEN", moderatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.actions.length()").value(2))
                .andExpect(jsonPath("$.actions[0].label").value("Strike"))
                .andExpect(jsonPath("$.actions[0].usesMax").value(1))
                .andExpect(jsonPath("$.actions[0].synergyGate.domain").value("Clockwork"))
                .andExpect(jsonPath("$.actions[0].synergyGate.minCount").value(4))
                .andExpect(jsonPath("$.actions[0].notes").doesNotExist())
                .andExpect(jsonPath("$.actions[0].steps[0].text").doesNotExist())
                .andExpect(jsonPath("$.actions[0].steps[1].damage.diceType").value("D8"))
                .andExpect(jsonPath("$.actions[1].steps[0].modifier.valueSource").value("HALF_AGILITY"));
    }

    @Test
    void reimport_ReorderedAndEdited_KeepsIdsAndAppliesTheChanges() throws Exception {
        importOnce(body("Lantern of Glass", STRIKE, GUARD), 0, 2, 0);
        Long strikeId = actions().get(0).getId();
        Long guardId = actions().get(1).getId();

        String edited = STRIKE.replace("Example notes.", "New notes.").replace("\"D8\"", "\"D10\"")
                .replace("\"notes\"", "\"endsOn\": \"LONG_REST\", \"notes\"");
        importOnce(body("Lantern of Glass", GUARD, edited), 2, 0, 0);

        assertThat(actions()).extracting(FeatureAction::getId).containsExactly(guardId, strikeId);
        FeatureAction strike = actions().get(1);
        assertThat(strike.getNotes()).isEqualTo("New notes.");
        assertThat(strike.getEndsOn()).isEqualTo(ResetCadence.LONG_REST);
        assertThat(strike.getSteps()).hasSize(2);
        assertThat(strike.getSteps().get(1).getDamage().getDiceType().name()).isEqualTo("D10");
        assertThat(stepCount()).isEqualTo(3);
    }

    @Test
    void reimport_ShapeChanged_ReplacesOnlyThatAction() throws Exception {
        importOnce(body("Lantern of Glass", STRIKE, GUARD), 0, 2, 0);
        Long strikeId = actions().get(0).getId();
        Long guardId = actions().get(1).getId();

        importOnce(body("Lantern of Glass", STRIKE.replace("LONG_REST", "ANY_REST"), GUARD), 1, 1, 1);

        assertThat(actions()).extracting(FeatureAction::getId)
                .doesNotContain(strikeId).endsWith(guardId).hasSize(2);
        assertThat(featureActionRepository.count()).isEqualTo(2);
        assertThat(stepCount()).isEqualTo(3);
    }

    @Test
    void importActions_CardThatFails_WritesNothingAndDoesNotStopOthers() throws Exception {
        String cards = card("Lantern of Glass", STRIKE) + ","
                + card("No Such Card", STRIKE.replace("CLOCKWORK", "NO_SUCH_DOMAIN"));
        importActions(adminToken, false, batch(cards))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardsMatched").value(1))
                .andExpect(jsonPath("$.failures[0].cardName").value("No Such Card"));
        assertThat(actions()).hasSize(1);

        importActions(adminToken, false, body("Lantern of Glass", STRIKE.replace("CLOCKWORK", "NO_SUCH_DOMAIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardsMatched").value(0))
                .andExpect(jsonPath("$.failures[0].reason").value(
                        "synergyGate.domain 'NO_SUCH_DOMAIN' is not a known domain"));
        assertThat(actions()).extracting(FeatureAction::getLabel).containsExactly("Strike");
    }

    @Test
    void importActions_DomainNamesThatDifferOnlyInCase_NeedsTheExactName() throws Exception {
        Domain upperCase = domainRepository.save(
                Domain.builder().name("CLOCKWORK").expansion(expansion).isOfficial(false).build());

        for (boolean dryRun : new boolean[] {true, false}) {
            importActions(adminToken, dryRun, body("Lantern of Glass", STRIKE.replace("CLOCKWORK", "clockwork")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.failures[0].reason").value(
                            "synergyGate.domain 'clockwork' matches more than one domain; use the exact name"));
        }

        importOnce(body("Lantern of Glass", STRIKE), 0, 1, 0);
        assertThat(actions().get(0).getSynergyGateDomain()).isEqualTo(upperCase);
    }

    // ==================== validation ====================

    @Test
    void importActions_InvalidBody_NamesEachField() throws Exception {
        String invalid = """
                {"actionType": "ACTIVE", "usesMax": 1, "usesMaxExpression": "example",
                 "synergyGate": {"domain": "CLOCKWORK"},
                 "steps": [
                   {"stepType": "NARRATIVE", "rendersChip": false, "text": "Example.", "range": "OUT_OF_RANGE"},
                   {"stepType": "SPEND_RESOURCE", "rendersChip": true, "amount": 1, "payer": "SELF"}]}
                """;
        String action = "$.fieldErrors['cards[0].features[0].actions[0].";

        importActions(adminToken, true, body("Lantern of Glass", invalid))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath(action + "usesMaxExclusive']").exists())
                .andExpect(jsonPath(action + "synergyGate.minCount']").exists())
                .andExpect(jsonPath(action + "steps[0].rangeAllowed']").exists())
                .andExpect(jsonPath(action + "steps[1].resource']")
                        .value("resource is required on a SPEND_RESOURCE step"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            {"actionType": "NO_SUCH_TYPE"}                                               | actionType
            {"actionType": "ACTIVE", "usesMax": "two"}                                   | usesMax
            {"actionType": "ACTIVE", "steps": [{"damage": {"diceType": "NO_SUCH_DIE"}}]} | steps[0].damage.diceType
            {"actionType": "ACTIVE", "steps": "not a list"}                              | steps
            """)
    void importActions_ValueOfTheWrongType_NamesTheField(String action, String path) throws Exception {
        String response = importActions(adminToken, true, body("Lantern of Glass", action))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.fieldErrors['cards[0].features[0].actions[0]." + path + "']")
                        .value("missing or not a valid value"))
                .andReturn().getResponse().getContentAsString();

        assertThat(response).doesNotContain("NO_SUCH", "jackson", "com.aboff");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            ''                            | body
            not json                      | body
            {"cards": [{"name": "Lantern  | cards[0].name
            """)
    void importActions_BrokenJson_NamesWhereItBreaks(String body, String path) throws Exception {
        importActions(adminToken, true, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['" + path + "']").value("missing or not a valid value"));
    }

    @Test
    void importActions_WithoutDryRun_IsBadRequest() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("Lantern of Glass", STRIKE))
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.dryRun").value("query parameter is required"));
        assertThat(featureActionRepository.count()).isZero();
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            {"cards": [null]}                                                 | cards[0]
            {"cards": [{"name": "Example", "features": [null]}]}              | cards[0].features[0]
            {"cards": [{"name": "Example", "features": [{"description": "Example.", "actions": [null]}]}]} | cards[0].features[0].actions[0]
            """)
    void importActions_NullEntry_NamesIt(String body, String path) throws Exception {
        importActions(adminToken, true, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['" + path + "']").value("must not be null"));
    }

    @ParameterizedTest(name = "{1}")
    @CsvSource(delimiter = '|', textBlock = """
            {"actionType": "ACTIVE", "steps": [null]} | steps[0]
            {"actionType": "ACTIVE", "steps": [{"stepType": "CRAFT", "rendersChip": true, "materials": [null]}]} | steps[0].materials[0]
            """)
    void importActions_NullStepOrMaterial_NamesIt(String action, String path) throws Exception {
        importActions(adminToken, true, body("Lantern of Glass", action))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['cards[0].features[0].actions[0]." + path + "']")
                        .value("must not be null"));
    }

    @Test
    void importActions_BlankText_CountsAsMissing() throws Exception {
        String blanks = """
                {"actionType": "ACTIVE", "label": "", "trigger": " ", "usesMaxExpression": "", "expiresOn": "",
                 "notes": "", "steps": [
                   {"stepType": "SPEND_RESOURCE", "rendersChip": true, "payer": "SELF", "resource": "HOPE",
                    "amount": 1, "amountExpression": "", "conditionApplied": "", "substitutesFor": "",
                    "choiceGroup": "", "choiceOption": "", "choicePicksExpression": "", "text": " "},
                   {"stepType": "DAMAGE", "rendersChip": true, "payer": "TARGET", "roller": "SELF",
                    "damage": {"diceCount": 1, "diceCountExpression": "", "diceType": "D6", "modifier": 1,
                               "modifierExpression": ""}},
                   {"stepType": "CRAFT", "rendersChip": true,
                    "materials": [{"resource": "", "amount": 1, "text": ""}]}]}
                """;
        importOnce(body("Lantern of Glass", blanks), 0, 1, 0);

        String stored = jsonMapper.writeValueAsString(featureActionService.toAdminResponses(
                featureRepository.findById(featureId).orElseThrow()));
        assertThat(stored).contains("HOPE").doesNotContain("\"\"", "\" \"");
    }

    @Test
    void importActions_BlankRequiredText_IsBadRequest() throws Exception {
        String blankResource = """
                {"actionType": "ACTIVE", "steps": [
                   {"stepType": "SPEND_RESOURCE", "rendersChip": true, "payer": "SELF", "resource": " ", "amount": 1}]}
                """;
        importActions(adminToken, true, body("Lantern of Glass", blankResource))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['cards[0].features[0].actions[0].steps[0].resource']").exists());
    }

    // ==================== helpers ====================

    private ResultActions importActions(String token, boolean dryRun, String body) throws Exception {
        ResultActions result = mockMvc.perform(post("/api/dh/feature-actions/import")
                .param("dryRun", String.valueOf(dryRun))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .cookie(new Cookie("AUTH_TOKEN", token)));
        // The test's session outlives the request; without this the next read would come from it.
        entityManager.flush();
        entityManager.clear();
        return result;
    }

    private void importOnce(String body, int kept, int added, int removed) throws Exception {
        importActions(adminToken, false, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cardsMatched").value(1))
                .andExpect(jsonPath("$.featuresWritten").value(1))
                .andExpect(jsonPath("$.actionsKept").value(kept))
                .andExpect(jsonPath("$.actionsAdded").value(added))
                .andExpect(jsonPath("$.actionsRemoved").value(removed));
    }

    private List<FeatureAction> actions() {
        return featureRepository.findById(featureId).orElseThrow().getActions();
    }

    private long stepCount() {
        return entityManager.createQuery(
                "SELECT COUNT(s) FROM FeatureActionStep s", Long.class).getSingleResult();
    }

    private static String body(String cardName, String... actions) {
        return batch(card(cardName, actions));
    }

    private static String card(String name, String... actions) {
        return """
                {"name": "%s", "features": [{"description": "%s", "actions": [%s]}]}
                """.formatted(name, FEATURE_TEXT, String.join(",", actions));
    }

    private static String batch(String cards) {
        return """
                {"batchId": "TEST-01", "cards": [%s]}
                """.formatted(cards);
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
