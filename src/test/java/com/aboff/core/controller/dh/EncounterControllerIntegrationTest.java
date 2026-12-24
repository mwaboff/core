package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.CreateEncounterRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRequest;
import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.entity.dh.Environment;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.enums.AdversaryType;
import com.aboff.core.model.enums.EncounterRunStatus;
import com.aboff.core.model.enums.EnvironmentType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.repository.dh.EnvironmentRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.security.JwtTokenProvider;
import com.aboff.core.service.dh.ContentAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.Cookie;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for EncounterController.
 * <p>
 * EncounterController had no integration test coverage before this Battle Point / encounter
 * model work. Focuses on what changed: party size and the Battle Point adjustments,
 * the richer per-instance adversary entries (label / tierOverride) alongside the deprecated
 * bare {@code adversaryIds} list, and the optional environment relation -- exercised against a
 * real Postgres so the new CHECK constraints and FK are actually validated, not just mocked.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class EncounterControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private ContentAccessService contentAccessService;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private EncounterRepository encounterRepository;

    @Autowired
    private AdversaryRepository adversaryRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private EnvironmentRepository environmentRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private EncounterRunRepository encounterRunRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User regularUser;
    private User otherUser;
    private User adminUser;
    private String userToken;
    private String otherUserToken;
    private String adminToken;
    private Expansion testExpansion;

    @BeforeEach
    void setUp() {
        regularUser = createUserWithRole("user", "user@example.com", Role.USER);
        otherUser = createUserWithRole("other", "other@example.com", Role.USER);
        adminUser = createUserWithRole("admin", "admin@example.com", Role.ADMIN);

        userToken = jwtTokenProvider.generateToken(regularUser);
        otherUserToken = jwtTokenProvider.generateToken(otherUser);
        adminToken = jwtTokenProvider.generateToken(adminUser);

        storeTokenInDatabase(regularUser.getId(), userToken);
        storeTokenInDatabase(otherUser.getId(), otherUserToken);
        storeTokenInDatabase(adminUser.getId(), adminToken);

        testExpansion = expansionRepository.save(Expansion.builder().name("Core Rulebook").isPublished(true).build());
    }

    @AfterEach
    void switchTheGateOff() {
        // The service is shared by every test that uses this application context
        ReflectionTestUtils.setField(contentAccessService, "srdGatingEnabled", false);
    }

    // ==================== NULL ADVERSARY ====================

    @Test
    void createEncounter_WithNullAdversary_Returns400() throws Exception {
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"Example\", \"adversaries\": [null]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateEncounter_WithNullAdversary_Returns400() throws Exception {
        Encounter encounter = encounterRepository.save(Encounter.builder()
                .name("Example").createdBy(regularUser).isOfficial(false).isPublic(false).build());

        mockMvc.perform(put("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"adversaries\": [null]}"))
                .andExpect(status().isBadRequest());
    }

    // ==================== CREATE: BATTLE POINTS ====================

    @Test
    void createEncounter_WithPartySizeAndAdjustments_ComputesSuggestedBudget() throws Exception {
        // Arrange - the rulebook's worked example: party of 4 -> budget 14
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Boss Fight")
                .partySize(4)
                .build();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.partySize").value(4))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(14))
                .andExpect(jsonPath("$.spentBattlePoints").value(0));
    }

    @Test
    void createEncounter_EightMinionsPartyFour_SpentIsTwoPoints() throws Exception {
        // Arrange - manual QA script's example: 8 Minions, party 4 -> 2 points spent, not 8
        Adversary minion = createAdversary("Goblin", AdversaryType.MINION, 1);
        List<CreateEncounterRequest.AdversaryEntry> entries = java.util.Collections.nCopies(8,
                CreateEncounterRequest.AdversaryEntry.builder().adversaryId(minion.getId()).build());

        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Goblin Swarm")
                .partySize(4)
                .adversaries(entries)
                .build();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.spentBattlePoints").value(2))
                .andExpect(jsonPath("$.adversaries.length()").value(8));
    }

    // ==================== ADJUSTMENTS THAT FOLLOW FROM THE ROSTER ====================

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            SOLO SOLO            | true  | false | 12
            SOLO SOLO SOLO       | true  | false | 12
            SOLO                 | false | false | 14
            STANDARD RANGED      | false | true  | 15
            MINION SOCIAL SKULK  | false | true  | 15
            STANDARD BRUISER     | false | false | 14
            STANDARD HORDE       | false | false | 14
            STANDARD LEADER      | false | false | 14
            """)
    void createEncounter_WithoutRosterAdjustmentsSent_WorksThemOutFromTheRoster(
            String roster, boolean twoPlusSolos, boolean noElites, int budget) throws Exception {
        postEncounter(roster, "")
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(twoPlusSolos))
                .andExpect(jsonPath("$.adjustmentNoElites").value(noElites))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(budget));
    }

    @Test
    void createEncounter_RosterAdjustmentsSentThatDisagreeWithTheRoster_RosterWins() throws Exception {
        postEncounter("BRUISER", ",\"adjustmentTwoPlusSolos\":true,\"adjustmentNoElites\":true")
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(false))
                .andExpect(jsonPath("$.adjustmentNoElites").value(false))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(14));
        postEncounter("SOLO SOLO", ",\"adjustmentTwoPlusSolos\":false,\"adjustmentHarder\":true")
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(true))
                .andExpect(jsonPath("$.adjustmentHarder").value(true))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(14));
    }

    @Test
    void updateEncounter_RosterAdjustmentsSentThatDisagreeWithTheRoster_RosterWins() throws Exception {
        Adversary solo = createAdversary("Dragon", AdversaryType.SOLO, 1);
        Encounter encounter = createEncounter("Fight", regularUser, false, false);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder()
                .partySize(4)
                .adversaryIds(List.of(solo.getId(), solo.getId()))
                .build();
        String body = objectMapper.writeValueAsString(request)
                .replaceFirst("\\{", "{\"adjustmentTwoPlusSolos\":false,\"adjustmentNoElites\":true,");

        mockMvc.perform(put("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(true))
                .andExpect(jsonPath("$.adjustmentNoElites").value(false))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(12));
    }

    @Test
    void createEncounter_EmptyRoster_HasNoRosterAdjustmentsTiersOrCounts() throws Exception {
        postEncounter("", "")
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(false))
                .andExpect(jsonPath("$.adjustmentNoElites").value(false))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(14))
                .andExpect(jsonPath("$.lowestTier").doesNotExist())
                .andExpect(jsonPath("$.highestTier").doesNotExist())
                .andExpect(jsonPath("$.adversaryTypeCounts").isEmpty());
    }

    @Test
    void createEncounter_MixedRoster_ReturnsTierRangeAndCountPerType() throws Exception {
        Adversary minion = createAdversary("Rat", AdversaryType.MINION, 2);
        Adversary leader = createAdversary("Captain", AdversaryType.LEADER, 2);
        String body = """
                {"name":"Mixed","partySize":4,"adversaries":[
                  {"adversaryId":%d},{"adversaryId":%d},
                  {"adversaryId":%d,"tierOverride":4},{"adversaryId":%d,"tierOverride":1}]}
                """.formatted(minion.getId(), minion.getId(), leader.getId(), leader.getId());

        postJson(body)
                .andExpect(jsonPath("$.lowestTier").value(1))
                .andExpect(jsonPath("$.highestTier").value(4))
                .andExpect(jsonPath("$.adversaryTypeCounts.MINION").value(2))
                .andExpect(jsonPath("$.adversaryTypeCounts.LEADER").value(2));
    }

    @Test
    void getEncounter_SavedWithOutdatedRosterAdjustments_ShowsTheCorrectedBudget() throws Exception {
        Adversary solo = createAdversary("Dragon", AdversaryType.SOLO, 1);
        Encounter encounter = createEncounter("Old Fight", regularUser, false, false);
        encounter.setPartySize(4);
        for (int order = 0; order < 2; order++) {
            encounter.getEncounterAdversaries().add(EncounterAdversary.builder()
                    .encounter(encounter).adversary(solo).displayOrder(order).build());
        }
        encounterRepository.saveAndFlush(encounter);

        mockMvc.perform(get("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adjustmentTwoPlusSolos").value(true))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(12));
    }

    private ResultActions postEncounter(String roster, String extraFields) throws Exception {
        String entries = Arrays.stream(roster.split(" "))
                .filter(type -> !type.isBlank())
                .map(type -> "{\"adversaryId\":"
                        + createAdversary(type, AdversaryType.valueOf(type), 1).getId() + "}")
                .collect(Collectors.joining(","));
        return postJson("{\"name\":\"Fight\",\"partySize\":4,\"adversaries\":[" + entries + "]" + extraFields + "}");
    }

    private ResultActions postJson(String body) throws Exception {
        return mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    @Test
    void createEncounter_PartySizeOutOfRange_Returns400() throws Exception {
        // Arrange - CHECK (party_size BETWEEN 1 AND 12), also enforced at the request layer
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Too Big")
                .partySize(13)
                .build();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    // ==================== CREATE: RICH ADVERSARY ENTRIES + BACKWARD COMPAT ====================

    @Test
    void createEncounter_WithLabelAndTierOverride_PersistsAndReturnsRetieredStatistics() throws Exception {
        // Arrange - a Tier 1 Standard retiered to Tier 3
        Adversary standard = createAdversary("Bandit", AdversaryType.STANDARD, 1);
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Retiered Fight")
                .adversaries(List.of(CreateEncounterRequest.AdversaryEntry.builder()
                        .adversaryId(standard.getId())
                        .label("Elite Bandit")
                        .tierOverride(3)
                        .build()))
                .build();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.adversaries[0].label").value("Elite Bandit"))
                .andExpect(jsonPath("$.adversaries[0].tierOverride").value(3))
                .andExpect(jsonPath("$.adversaries[0].retieredStatistics.difficulty").value(17))
                .andExpect(jsonPath("$.adversaries[0].retieredStatistics.majorThreshold").value(20))
                .andExpect(jsonPath("$.adversaries[0].retieredStatistics.severeThreshold").value(32))
                .andExpect(jsonPath("$.adversaries[0].retieredStatistics.attackModifier").value(3));
    }

    @Test
    void createEncounter_WithLegacyAdversaryIds_StillWorks() throws Exception {
        // Arrange - backward compatibility with the deprecated bare adversaryIds list
        Adversary goblin = createAdversary("Goblin", AdversaryType.MINION, 1);
        String requestJson = """
            {
                "name": "Legacy Ambush",
                "adversaryIds": [%d, %d]
            }
            """.formatted(goblin.getId(), goblin.getId());

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.adversaries.length()").value(2));
    }

    // ==================== CREATE: ENVIRONMENT ====================

    @Test
    void createEncounter_WithEnvironmentId_SetsEnvironmentAndSupportsExpand() throws Exception {
        // Arrange
        Environment environment = createEnvironment("Collapsing Bridge");
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Bridge Fight")
                .environmentId(environment.getId())
                .build();

        // Act
        String responseJson = mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.environmentId").value(environment.getId()))
                .andReturn().getResponse().getContentAsString();

        Long encounterId = objectMapper.readTree(responseJson).get("id").asLong();

        // Assert - expand=environment includes the full object
        mockMvc.perform(get("/api/dh/encounters/{id}", encounterId)
                        .param("expand", "environment")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environment.name").value("Collapsing Bridge"));
    }

    @Test
    void createEncounter_WithInvalidEnvironmentId_Returns404() throws Exception {
        // Arrange
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Bad Environment")
                .environmentId(99999L)
                .build();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound());
    }

    // ==================== READ: ENVIRONMENT ====================

    @Test
    void getEncounter_EnvironmentSwitchedOffByTheGate_ReturnsOnlyAStub() throws Exception {
        ReflectionTestUtils.setField(contentAccessService, "srdGatingEnabled", true);
        Environment environment = createEnvironmentWithFeature("Collapsing Bridge");
        Encounter encounter = createEncounter(null, environment);

        mockMvc.perform(get("/api/dh/encounters/{id}", encounter.getId())
                        .param("expand", "environment")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ambush"))
                .andExpect(jsonPath("$.environment.restricted").value(true))
                .andExpect(jsonPath("$.environment.id").value(environment.getId()))
                .andExpect(jsonPath("$.environment.expansionName").value("Core Rulebook"))
                .andExpect(jsonPath("$.environment.name").doesNotExist())
                .andExpect(jsonPath("$.environment.difficulty").doesNotExist())
                .andExpect(jsonPath("$.environment.featureIds").doesNotExist());
    }

    @Test
    void getAllEncounters_WithEnvironments_ReadsThemAllAtOnce() throws Exception {
        for (int i = 1; i <= 5; i++) {
            createEncounter(null, createEnvironmentWithFeature("Scene " + i));
        }

        long withoutEnvironments = statementsToList("");
        long withEnvironments = statementsToList("environment");

        // One each for the environments, their expansion and their features, however many there are
        assertThat(withEnvironments - withoutEnvironments).isEqualTo(3);
    }

    private long statementsToList(String expand) throws Exception {
        entityManager.flush();
        entityManager.clear();
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(get("/api/dh/encounters")
                            .param("expand", expand)
                            .with(user(new CustomUserDetails(regularUser))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(5));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private Environment createEnvironmentWithFeature(String name) {
        Feature feature = featureRepository.save(Feature.builder()
                .name("Example").featureType(FeatureType.ENVIRONMENT).isOfficial(false).build());
        Environment environment = createEnvironment(name);
        environment.setFeatures(new HashSet<>(Set.of(feature)));
        return environmentRepository.save(environment);
    }

    // ==================== GET ALL: creatorId FILTER ====================

    @Test
    void getAllEncounters_NoCreatorIdFilter_ReturnsOwnPlusPublicPlusOfficial() throws Exception {
        // Arrange - unchanged existing behaviour: own private, someone else's public, and official
        // all show up when no creatorId is supplied
        createEncounter("Mine", regularUser, false, false);
        createEncounter("Their Public One", otherUser, false, true);
        createEncounter("Their Private One", otherUser, false, false);
        createEncounter("Official", adminUser, true, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].name", org.hamcrest.Matchers.containsInAnyOrder(
                        "Mine", "Their Public One", "Official")));
    }

    @Test
    void getAllEncounters_CreatorIdIsCaller_ReturnsOnlyOwnEncounters() throws Exception {
        // Arrange
        Encounter mine = createEncounter("Mine", regularUser, false, false);
        createEncounter("Their Public One", otherUser, false, true);
        createEncounter("Official", adminUser, true, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", regularUser.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(mine.getId()));
    }

    @Test
    void getAllEncounters_CreatorIdIsAnotherUser_OnlyReturnsThatUsersPublicAndOfficialEncounters() throws Exception {
        // Arrange - this pins the load-bearing behaviour: filtering to another user's ID must
        // never leak their private encounters, only whatever was already visible under the
        // official/public/own rules
        createEncounter("Their Public One", otherUser, false, true);
        Encounter theirPrivate = createEncounter("Their Private One", otherUser, false, false);
        createEncounter("Mine", regularUser, false, false);

        // Act & Assert - regularUser filters to otherUser's ID
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", otherUser.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Their Public One"));

        // Sanity check the private one really exists and is otherUser's, so the omission above
        // is the visibility rule at work and not just an empty fixture
        assertThat(encounterRepository.findByIdAndDeletedAtIsNull(theirPrivate.getId())).isPresent();
    }

    @Test
    void getAllEncounters_CreatorIdOwnerFilteringToOwnPrivate_SeesItViaTheOtherToken() throws Exception {
        // Arrange - otherUser filtering to their own ID (as the authenticated caller) sees their
        // own private encounter, confirming the narrowing composes with "own" visibility too
        Encounter theirPrivate = createEncounter("Their Private One", otherUser, false, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", otherUser.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", otherUserToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(theirPrivate.getId()));
    }

    @Test
    void getAllEncounters_CreatorIdIsNonexistentUser_ReturnsEmptyPage() throws Exception {
        // Arrange
        createEncounter("Mine", regularUser, false, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", "999999")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());
    }

    @Test
    void getAllEncounters_CreatorIdWithPaging_AppliesBothTogether() throws Exception {
        // Arrange - three of the caller's own encounters, paged at size 2
        createEncounter("Alpha", regularUser, false, false);
        createEncounter("Bravo", regularUser, false, false);
        createEncounter("Charlie", regularUser, false, false);

        // Act & Assert - page 0
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", regularUser.getId().toString())
                        .param("page", "0")
                        .param("size", "2")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2));

        // Act & Assert - page 1 has the remainder
        mockMvc.perform(get("/api/dh/encounters")
                        .param("creatorId", regularUser.getId().toString())
                        .param("page", "1")
                        .param("size", "2")
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void getAllEncounters_AdminIncludeDeletedWithCreatorId_ReturnsThatCreatorsSoftDeletedEncounters() throws Exception {
        // Arrange - a soft-deleted encounter for otherUser, plus an undeleted one for regularUser
        // as a distractor that must not show up in the creatorId-scoped result
        Encounter deleted = createEncounter("Their Deleted Fight", otherUser, false, false);
        deleted.softDelete();
        encounterRepository.save(deleted);
        createEncounter("Mine, Not Deleted", regularUser, false, false);

        // Act & Assert - admin, includeDeleted=true, creatorId=otherUser routes through the
        // admin-only findAllWithFilters query and surfaces the soft-deleted row
        mockMvc.perform(get("/api/dh/encounters")
                        .param("includeDeleted", "true")
                        .param("creatorId", otherUser.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(deleted.getId()))
                .andExpect(jsonPath("$.content[0].deletedAt").isNotEmpty());
    }

    @Test
    void getAllEncounters_NonAdminIncludeDeletedWithCreatorId_IgnoresIncludeDeletedAndStaysVisibilityScoped() throws Exception {
        // Arrange - same soft-deleted encounter, but the caller lacks ADMIN+, so includeDeleted
        // must be ignored and the request must fall through to the visibility-scoped query
        // (findAccessibleWithFilters), which excludes soft-deleted rows regardless of creatorId
        Encounter deleted = createEncounter("Their Deleted Fight", otherUser, false, false);
        deleted.softDelete();
        encounterRepository.save(deleted);

        // Act & Assert - regularUser, includeDeleted=true, creatorId=otherUser
        mockMvc.perform(get("/api/dh/encounters")
                        .param("includeDeleted", "true")
                        .param("creatorId", otherUser.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.content").isEmpty());
    }

    // ==================== UPDATE ====================

    @Test
    void updateEncounter_PartialUpdate_OnlyChangesProvidedFields() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("Original Name", regularUser, false, false);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder().partySize(6).build();

        // Act & Assert
        mockMvc.perform(put("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Original Name"))
                .andExpect(jsonPath("$.partySize").value(6));
    }

    @Test
    void updateEncounter_NonCreatorNonModerator_Returns403() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("Someone Else's", otherUser, false, false);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder().name("Hacked").build();

        // Act & Assert
        mockMvc.perform(put("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    // ==================== GET: MULTI-TIER PARTY & VISIBILITY ====================

    @Test
    void getEncounterById_PrivateAsNonCreator_Returns404() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("Secret Plan", otherUser, false, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getEncounterById_NoPartySizeOrAdversaries_ReturnsBaseBudgetAndZeroSpent() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("Empty Encounter", regularUser, false, false);

        // Act & Assert
        mockMvc.perform(get("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentBattlePoints").value(0))
                .andExpect(jsonPath("$.suggestedBattlePoints").value(2));
    }

    // ==================== COPY ====================

    @Test
    void copyEncounter_CarriesOverPartySizeAdjustmentsEnvironmentAndInstanceFields() throws Exception {
        // Arrange - this is the bug the design exists to fix: copying an encounter used to
        // silently drop per-instance data. Build an original with every carry-over field set.
        Environment environment = createEnvironment("Collapsing Bridge");
        Adversary standard = createAdversary("Bandit", AdversaryType.STANDARD, 1);

        CreateEncounterRequest createRequest = CreateEncounterRequest.builder()
                .name("Original Fight")
                .partySize(4)
                .adjustmentHarder(true)
                .environmentId(environment.getId())
                .adversaries(List.of(CreateEncounterRequest.AdversaryEntry.builder()
                        .adversaryId(standard.getId())
                        .label("Elite Bandit")
                        .tierOverride(3)
                        .build()))
                .build();

        String createResponseJson = mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long originalId = objectMapper.readTree(createResponseJson).get("id").asLong();

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters/{id}/copy", originalId)
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Original Fight (Copy)"))
                .andExpect(jsonPath("$.originalEncounterId").value(originalId))
                .andExpect(jsonPath("$.partySize").value(4))
                .andExpect(jsonPath("$.adjustmentHarder").value(true))
                .andExpect(jsonPath("$.environmentId").value(environment.getId()))
                .andExpect(jsonPath("$.adversaries.length()").value(1))
                .andExpect(jsonPath("$.adversaries[0].label").value("Elite Bandit"))
                .andExpect(jsonPath("$.adversaries[0].tierOverride").value(3))
                .andExpect(jsonPath("$.adversaries[0].displayOrder").value(0));
    }

    @Test
    void copyEncounter_OfPublicEncounter_IsPrivateAndUnofficialForCopier() throws Exception {
        // Arrange - copying someone else's public encounter should not carry over official
        // status, and the copy should be private to the copying user by default
        Encounter original = createEncounter("Shared Plan", otherUser, false, true);

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters/{id}/copy", original.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isPublic").value(false))
                .andExpect(jsonPath("$.isOfficial").value(false))
                .andExpect(jsonPath("$.creatorId").value(regularUser.getId()));
    }

    @Test
    void copyEncounter_PrivateAsNonCreator_Returns404() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("Secret Plan", otherUser, false, false);

        // Act & Assert
        mockMvc.perform(post("/api/dh/encounters/{id}/copy", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isNotFound());
    }

    // ==================== DELETE ====================

    @Test
    void deleteEncounter_AsCreator_Returns204() throws Exception {
        // Arrange
        Encounter encounter = createEncounter("To Delete", regularUser, false, false);

        // Act & Assert
        mockMvc.perform(delete("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isNoContent());

        Encounter deleted = encounterRepository.findById(encounter.getId()).orElseThrow();
        assertThat(deleted.getDeletedAt()).isNotNull();
    }

    @Test
    void deleteEncounter_WithAnActiveRun_AlsoDiscardsTheRun() throws Exception {
        // Arrange -- a live fight must not survive as an orphan once its encounter is gone.
        Encounter encounter = createEncounter("Ambush With A Live Run", regularUser, false, false);
        EncounterRun run = EncounterRun.builder()
                .encounter(encounter)
                .startedBy(regularUser)
                .status(EncounterRunStatus.ACTIVE)
                .build();
        run = encounterRunRepository.save(run);

        // Act
        mockMvc.perform(delete("/api/dh/encounters/{id}", encounter.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isNoContent());

        // Assert
        assertThat(encounterRunRepository.findById(run.getId())).isEmpty();
    }

    // ==================== CAMPAIGN ACCESS ====================

    @Test
    void createEncounter_WithCampaignTheCallerRuns_SetsCampaign() throws Exception {
        Campaign campaign = createCampaign(otherUser, regularUser);
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Ambush")
                .campaignId(campaign.getId())
                .build();

        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").value(campaign.getId()));
    }

    @Test
    void createEncounter_WithCampaignTheCallerDoesNotRun_Returns403() throws Exception {
        Campaign campaign = createCampaign(otherUser);
        CreateEncounterRequest request = CreateEncounterRequest.builder()
                .name("Ambush")
                .campaignId(campaign.getId())
                .build();

        mockMvc.perform(post("/api/dh/encounters")
                        .cookie(new Cookie("AUTH_TOKEN", userToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());

        assertThat(encounterRepository.findAll()).isEmpty();
    }

    @Test
    void updateEncounter_ToCampaignTheCallerDoesNotRun_Returns403() throws Exception {
        Encounter encounter = createEncounter(null, null);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder()
                .campaignId(createCampaign(otherUser).getId())
                .build();

        updateEncounter(encounter, request, userToken).andExpect(status().isForbidden());

        assertThat(encounter.getCampaign()).isNull();
    }

    @Test
    void updateEncounter_ByModerator_CanSetAnyCampaign() throws Exception {
        Encounter encounter = createEncounter(null, null);
        Campaign campaign = createCampaign(otherUser);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder()
                .campaignId(campaign.getId())
                .build();

        updateEncounter(encounter, request, adminToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").value(campaign.getId()));
    }

    // ==================== UPDATE: CAMPAIGN AND ENVIRONMENT ====================

    @Test
    void updateEncounter_WithoutCampaignOrEnvironment_LeavesBothAlone() throws Exception {
        // The owner does not run this campaign, and must still be able to edit the encounter
        Campaign campaign = createCampaign(otherUser);
        Environment environment = createEnvironment("Collapsing Bridge");
        Encounter encounter = createEncounter(campaign, environment);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder().name("Renamed").build();

        updateEncounter(encounter, request, userToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"))
                .andExpect(jsonPath("$.campaignId").value(campaign.getId()))
                .andExpect(jsonPath("$.environmentId").value(environment.getId()));
    }

    @Test
    void updateEncounter_WithClearFlags_RemovesCampaignAndEnvironment() throws Exception {
        Encounter encounter = createEncounter(createCampaign(otherUser), createEnvironment("Collapsing Bridge"));
        UpdateEncounterRequest request = UpdateEncounterRequest.builder()
                .clearCampaign(true)
                .clearEnvironment(true)
                .build();

        updateEncounter(encounter, request, userToken).andExpect(status().isOk());

        assertThat(encounter.getCampaign()).isNull();
        assertThat(encounter.getEnvironment()).isNull();
    }

    @Test
    void updateEncounter_WithClearFlagAndValue_Clears() throws Exception {
        Campaign campaign = createCampaign(otherUser);
        Environment environment = createEnvironment("Collapsing Bridge");
        Encounter encounter = createEncounter(campaign, environment);
        UpdateEncounterRequest request = UpdateEncounterRequest.builder()
                .campaignId(campaign.getId())
                .clearCampaign(true)
                .environmentId(environment.getId())
                .clearEnvironment(true)
                .build();

        updateEncounter(encounter, request, userToken).andExpect(status().isOk());

        assertThat(encounter.getCampaign()).isNull();
        assertThat(encounter.getEnvironment()).isNull();
    }

    // ==================== HELPER METHODS ====================

    // ==================== WHAT MAY BE PUT IN AN ENCOUNTER ====================

    @Test
    void createEncounter_WithAnotherUsersPrivateAdversaryOrEnvironment_Returns404() throws Exception {
        Adversary adversary = createPrivateAdversary(otherUser);
        Environment environment = createPrivateEnvironment(otherUser);

        for (String field : List.of(
                "\"adversaries\":[{\"adversaryId\":" + adversary.getId() + "}]",
                "\"adversaryIds\":[" + adversary.getId() + "]",
                "\"environmentId\":" + environment.getId())) {
            mockMvc.perform(post("/api/dh/encounters")
                            .cookie(new Cookie("AUTH_TOKEN", userToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"Ambush\"," + field + "}"))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void createEncounter_WithOwnPrivateAdversaryAndEnvironment_Returns201() throws Exception {
        Adversary adversary = createPrivateAdversary(regularUser);
        Environment environment = createPrivateEnvironment(regularUser);

        postJson("{\"name\":\"Ambush\",\"adversaryIds\":[" + adversary.getId() + "],\"environmentId\":"
                + environment.getId() + "}");
    }

    @Test
    void addAdversaryToEncounter_AnotherUsersPrivateOne_Returns404() throws Exception {
        Encounter encounter = createEncounter("Ambush", regularUser, false, false);
        Long adversaryId = createPrivateAdversary(otherUser).getId();

        mockMvc.perform(post("/api/dh/encounters/{id}/adversaries", encounter.getId())
                        .param("adversaryId", adversaryId.toString())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/dh/encounters/{id}/adversaries", encounter.getId())
                        .param("adversaryId", adversaryId.toString())
                        .cookie(new Cookie("AUTH_TOKEN", adminToken)))
                .andExpect(status().isOk());
    }

    @Test
    void updateEncounter_BringingInAnotherUsersPrivateAdversaryOrEnvironment_Returns404() throws Exception {
        Encounter encounter = createEncounter("Ambush", regularUser, false, false);

        updateEncounter(encounter, UpdateEncounterRequest.builder()
                .adversaryIds(List.of(createPrivateAdversary(otherUser).getId())).build(), userToken)
                .andExpect(status().isNotFound());
        updateEncounter(encounter, UpdateEncounterRequest.builder()
                .environmentId(createPrivateEnvironment(otherUser).getId()).build(), userToken)
                .andExpect(status().isNotFound());
    }

    @Test
    void copyOfAPublicEncounter_WithItsCreatorsPrivateContent_CanBeSavedAndPlayed() throws Exception {
        Adversary adversary = createPrivateAdversary(otherUser);
        Environment environment = createPrivateEnvironment(otherUser);
        Encounter shared = createEncounter("Shared", otherUser, false, true);
        shared.setEnvironment(environment);
        shared.getEncounterAdversaries().add(
                EncounterAdversary.builder().encounter(shared).adversary(adversary).displayOrder(0).build());
        encounterRepository.save(shared);

        String copy = mockMvc.perform(post("/api/dh/encounters/{id}/copy", shared.getId())
                        .cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long copyId = objectMapper.readTree(copy).get("id").asLong();
        UpdateEncounterRequest save = UpdateEncounterRequest.builder()
                .name("Mine now")
                .environmentId(environment.getId())
                .clearEnvironment(false)
                .adversaries(Collections.nCopies(2,
                        CreateEncounterRequest.AdversaryEntry.builder().adversaryId(adversary.getId()).build()))
                .build();

        updateEncounter(encounterRepository.findById(copyId).orElseThrow(), save, userToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Mine now"))
                .andExpect(jsonPath("$.environmentId").value(environment.getId()))
                .andExpect(jsonPath("$.adversaries.length()").value(2));
        mockMvc.perform(post("/api/dh/encounters/{id}/runs", copyId).cookie(new Cookie("AUTH_TOKEN", userToken)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.adversaries[0].adversary.name").value(adversary.getName()))
                .andExpect(jsonPath("$.environment.name").value(environment.getName()));
    }

    @Test
    void updateEncounter_AfterItsPrivateAdversaryWasTakenOut_CannotBringItBack() throws Exception {
        Adversary adversary = createPrivateAdversary(otherUser);
        Encounter encounter = createEncounter("Ambush", regularUser, false, false);
        encounter.getEncounterAdversaries().add(
                EncounterAdversary.builder().encounter(encounter).adversary(adversary).displayOrder(0).build());
        encounterRepository.save(encounter);

        updateEncounter(encounter, UpdateEncounterRequest.builder().adversaryIds(List.of()).build(), userToken)
                .andExpect(status().isOk());
        updateEncounter(encounter,
                UpdateEncounterRequest.builder().adversaryIds(List.of(adversary.getId())).build(), userToken)
                .andExpect(status().isNotFound());
    }

    @Test
    void updateEncounter_WithClearEnvironment_RemovesOneTheCallerMayNotView() throws Exception {
        Encounter encounter = createEncounter(null, createPrivateEnvironment(otherUser));

        updateEncounter(encounter, UpdateEncounterRequest.builder().clearEnvironment(true).build(), userToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environmentId").doesNotExist());
    }

    private Adversary createPrivateAdversary(User creator) {
        Adversary adversary = createAdversary("Homemade Horror", AdversaryType.STANDARD, 1);
        adversary.setIsOfficial(false);
        adversary.setIsPublic(false);
        adversary.setCreatedBy(creator);
        return adversaryRepository.save(adversary);
    }

    private Environment createPrivateEnvironment(User creator) {
        Environment environment = createEnvironment("Homemade Hollow");
        environment.setIsOfficial(false);
        environment.setIsPublic(false);
        environment.setCreatedBy(creator);
        return environmentRepository.save(environment);
    }

    private User createUserWithRole(String username, String email, Role role) {
        User user = User.builder().username(username).email(email).role(role).build();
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

    private Adversary createAdversary(String name, AdversaryType type, int tier) {
        Adversary adversary = Adversary.builder()
                .name(name)
                .expansion(testExpansion)
                .isOfficial(true)
                .isPublic(true)
                .createdBy(adminUser)
                .adversaryType(type)
                .tier(tier)
                .difficulty(10)
                .majorThreshold(5)
                .severeThreshold(10)
                .hitPointMax(10)
                .hitPointMarked(0)
                .stressMax(5)
                .stressMarked(0)
                .build();
        return adversaryRepository.save(adversary);
    }

    private Campaign createCampaign(User creator, User... gameMasters) {
        return campaignRepository.save(Campaign.builder()
                .name("The Long Road")
                .creator(creator)
                .gameMasters(new HashSet<>(List.of(gameMasters)))
                .build());
    }

    private Encounter createEncounter(Campaign campaign, Environment environment) {
        return encounterRepository.save(Encounter.builder()
                .name("Ambush")
                .createdBy(regularUser)
                .isOfficial(false)
                .isPublic(false)
                .campaign(campaign)
                .environment(environment)
                .build());
    }

    private ResultActions updateEncounter(Encounter encounter, UpdateEncounterRequest request, String token)
            throws Exception {
        return mockMvc.perform(put("/api/dh/encounters/" + encounter.getId())
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
    }

    private Environment createEnvironment(String name) {
        Environment environment = Environment.builder()
                .name(name)
                .tier(1)
                .environmentType(EnvironmentType.EXPLORATION)
                .difficulty(11)
                .isOfficial(true)
                .isPublic(true)
                .createdBy(adminUser)
                .expansion(testExpansion)
                .build();
        return environmentRepository.save(environment);
    }

    private Encounter createEncounter(String name, User creator, boolean isOfficial, boolean isPublic) {
        Encounter encounter = Encounter.builder()
                .name(name)
                .createdBy(creator)
                .isOfficial(isOfficial)
                .isPublic(isPublic)
                .build();
        return encounterRepository.save(encounter);
    }
}
