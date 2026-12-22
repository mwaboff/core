package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;

import jakarta.servlet.http.Cookie;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Controller-level authorization tests for {@link FeatureActionImportController}. Exercises the
 * {@code @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")} gate and the {@code /import} request
 * mapping -- both otherwise unexercised, since no other test targets this controller.
 * <p>
 * Harness copied from {@code ArmorControllerIntegrationTest}: this is the codebase's existing
 * pattern for verifying {@code @PreAuthorize} at the controller layer (real Spring context, real
 * DB-backed users/tokens via {@code AUTH_TOKEN} cookies, no mocked service layer -- per this
 * project's testing rules, integration tests avoid {@code @MockBean} to preserve Spring context
 * caching).
 * </p>
 * <p>
 * The request body is a shard with a card name that cannot match any existing {@code DomainCard},
 * run with {@code dryRun=true}. That's enough to exercise the auth gate and mapping without
 * writing to the database or depending on card fixture data: allowed roles reach the service and
 * get a 200 with a reported alignment failure, while disallowed roles never reach it.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class FeatureActionImportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private String adminToken;
    private String ownerToken;
    private String userToken;

    private static final String SHARD_BODY = """
            {
              "batch_id": "TEST-01",
              "cards": [
                { "name": "Nonexistent Card XYZ", "card_type": "DOMAIN" }
              ]
            }
            """;

    @BeforeEach
    void setUp() {
        User adminUser = createUserWithRole("import-admin", "import-admin@example.com", Role.ADMIN);
        User ownerUser = createUserWithRole("import-owner", "import-owner@example.com", Role.OWNER);
        User regularUser = createUserWithRole("import-user", "import-user@example.com", Role.USER);

        adminToken = jwtTokenProvider.generateToken(adminUser);
        ownerToken = jwtTokenProvider.generateToken(ownerUser);
        userToken = jwtTokenProvider.generateToken(regularUser);

        storeTokenInDatabase(adminUser.getId(), adminToken);
        storeTokenInDatabase(ownerUser.getId(), ownerToken);
        storeTokenInDatabase(regularUser.getId(), userToken);
    }

    @Test
    void importShard_AsAdmin_IsPermitted() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SHARD_BODY)
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isOk());
    }

    @Test
    void importShard_AsOwner_IsPermitted() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SHARD_BODY)
                        .cookie(new Cookie("AUTH_TOKEN", ownerToken)))
                .andExpect(status().isOk());
    }

    @Test
    void importShard_AsRegularUser_IsForbidden() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SHARD_BODY)
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void importShard_Unauthenticated_IsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SHARD_BODY))
                .andExpect(status().isUnauthorized());
    }

    /**
     * An invented card in the shard files' snake_case format. Verifies the endpoint's DTOs
     * deserialize that format end-to-end, including nested cards/features/actions/steps/damage.
     */
    private static final String SNAKE_CASE_FRAGMENT = """
            {
              "batch_id": "TEST-02",
              "cards": [
                {
                  "name": "Example Test Card",
                  "card_type": "DOMAIN",
                  "expansion": "CORE",
                  "level": 1,
                  "domain": "ARCANA",
                  "recall_cost": 1,
                  "subtype": "Spell",
                  "source_file": "example.md",
                  "source_line_range": { "start": 20, "end": 29 },
                  "features": [
                    {
                      "name": "Example Test Card",
                      "description": "Example feature description.",
                      "feature_type": "DOMAIN",
                      "notes": "Example note.",
                      "actions": [
                        {
                          "display_order": 0,
                          "action_type": "TOGGLE",
                          "expires_on": "Example expiry.",
                          "requires_gm": false,
                          "notes": "Example action note.",
                          "steps": [
                            {
                              "display_order": 0,
                              "step_type": "GAIN_RESOURCE",
                              "renders_chip": true,
                              "resource": "TOKEN",
                              "amount_expression": "example token count",
                              "payer": "SELF",
                              "text": "Example step text."
                            }
                          ]
                        },
                        {
                          "display_order": 1,
                          "action_type": "ACTIVE",
                          "requires_gm": false,
                          "steps": [
                            {
                              "display_order": 0,
                              "step_type": "ROLL",
                              "renders_chip": true,
                              "payer": null,
                              "roller": "SELF",
                              "roll_type": "SPELLCAST",
                              "range": "FAR",
                              "text": "Example step text."
                            },
                            {
                              "display_order": 1,
                              "step_type": "SPEND_RESOURCE",
                              "renders_chip": true,
                              "resource": "TOKEN",
                              "amount_expression": "example spend count",
                              "payer": "SELF",
                              "text": "Example step text."
                            }
                          ]
                        },
                        {
                          "display_order": 2,
                          "action_type": "ACTIVE",
                          "requires_gm": false,
                          "steps": [
                            {
                              "display_order": 0,
                              "step_type": "DAMAGE",
                              "renders_chip": true,
                              "payer": "TARGET",
                              "roller": "SELF",
                              "damage": {
                                "dice_count_expression": "example dice count",
                                "dice_type": "D10",
                                "modifier": null,
                                "damage_type": "MAGIC"
                              },
                              "damage_scale": "FULL",
                              "text": "Example step text."
                            }
                          ]
                        },
                        {
                          "display_order": 3,
                          "action_type": "ACTIVE",
                          "requires_gm": false,
                          "steps": [
                            {
                              "display_order": 0,
                              "step_type": "SPEND_RESOURCE",
                              "renders_chip": true,
                              "resource": "STRESS",
                              "amount": 1,
                              "payer": "SELF",
                              "text": "Example step text."
                            },
                            {
                              "display_order": 1,
                              "step_type": "GAIN_RESOURCE",
                              "renders_chip": true,
                              "resource": "TOKEN",
                              "amount_expression": "example refill count",
                              "payer": "SELF",
                              "text": "Example step text."
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
              ]
            }
            """;

    @Test
    void importShard_SnakeCaseFragment_DeserializesEndToEnd() throws Exception {
        // No DomainCard fixture named "Example Test Card" exists in this test's DB, so the card is
        // guaranteed to fail alignment (0 matches) -- but that failure only happens AFTER
        // @NotBlank/@NotNull bean validation passes, which requires every snake_case field
        // (card_type, feature description, action_type, step_type, display_order, damage.dice_type)
        // to have actually deserialized. A 400 here means snake_case parsing silently produced
        // nulls; a 200 with a "no match" failure proves the whole nested structure populated.
        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", "true")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SNAKE_CASE_FRAGMENT)
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value("TEST-02"))
                .andExpect(jsonPath("$.cardsInShard").value(1))
                .andExpect(jsonPath("$.cardsMatched").value(0))
                .andExpect(jsonPath("$.cardsFailed").value(1))
                .andExpect(jsonPath("$.failures[0].cardName").value("Example Test Card"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false"})
    void importShard_PayloadViolatingTableConstraints_IsBadRequest(String dryRun) throws Exception {
        String body = """
                {
                  "batch_id": "TEST-03",
                  "cards": [
                    {
                      "name": "Example Test Card",
                      "card_type": "DOMAIN",
                      "features": [
                        {
                          "description": "Example feature description.",
                          "actions": [
                            {
                              "display_order": 0,
                              "action_type": "ACTIVE",
                              "uses_max": 1,
                              "uses_max_expression": "example",
                              "synergy_gate": { "domain": "ARCANA" },
                              "steps": [
                                {
                                  "display_order": 0,
                                  "step_type": "NARRATIVE",
                                  "renders_chip": false,
                                  "range": "OUT_OF_RANGE"
                                }
                              ]
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;
        String action = "cards[0].features[0].actions[0].";

        mockMvc.perform(post("/api/dh/feature-actions/import")
                        .param("dryRun", dryRun)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['" + action + "usesMaxExclusive']").exists())
                .andExpect(jsonPath("$.fieldErrors['" + action + "synergyGate.minCount']").exists())
                .andExpect(jsonPath("$.fieldErrors['" + action + "steps[0].rangeAllowed']").exists());
    }

    // ==================== HELPER METHODS ====================

    private User createUserWithRole(String username, String email, Role role) {
        User user = User.builder()
                .username(username)
                .email(email)
                .role(role)
                .build();
        return userRepository.save(user);
    }

    private void storeTokenInDatabase(Long userId, String token) {
        String tokenHash = jwtTokenProvider.hashToken(token);
        ActiveToken activeToken = ActiveToken.builder()
                .userId(userId)
                .tokenHash(tokenHash)
                .deviceInfo("Test Device")
                .ipAddress("127.0.0.1")
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(30))
                .build();
        activeTokenRepository.save(activeToken);
    }
}
