package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.AddEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.request.CreateEncounterRunRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRunAdversaryRequest;
import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.Condition;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.entity.dh.EncounterRunAdversary;
import com.aboff.core.model.entity.dh.EncounterRunAdversaryCondition;
import com.aboff.core.model.entity.dh.Environment;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Experience;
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
import com.aboff.core.repository.dh.ConditionRepository;
import com.aboff.core.repository.dh.EncounterAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryConditionRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.repository.dh.EnvironmentRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.repository.dh.ExperienceRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for {@code /api/dh/encounters/{id}/runs} and {@code /api/dh/encounter-runs}.
 * <p>
 * Exercises the full authorization matrix (owner / campaign GM / unrelated user / MODERATOR+,
 * for both a standalone and a campaign-tagged run) against a real Postgres, so the new CHECK
 * constraints and FKs are actually validated, not just mocked. Also proves the two properties
 * the whole feature exists for: a user with <strong>no campaign membership at all</strong> can
 * start and play a standalone run, and editing the source encounter mid-run cannot corrupt a
 * run already in progress.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class EncounterRunControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private EncounterRepository encounterRepository;

    @Autowired
    private EncounterAdversaryRepository encounterAdversaryRepository;

    @Autowired
    private EncounterRunRepository encounterRunRepository;

    @Autowired
    private EncounterRunAdversaryRepository encounterRunAdversaryRepository;

    @Autowired
    private EncounterRunAdversaryConditionRepository runConditionRepository;

    @Autowired
    private ConditionRepository conditionRepository;

    @Autowired
    private AdversaryRepository adversaryRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private ExperienceRepository experienceRepository;

    @Autowired
    private EnvironmentRepository environmentRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private EntityManager entityManager;

    private User creator;
    private User gm;
    private User player;
    private User outsider;
    private User moderator;
    private String creatorToken;
    private String gmToken;
    private String playerToken;
    private String outsiderToken;
    private String moderatorToken;
    private Expansion testExpansion;
    private Campaign testCampaign;
    private Encounter testEncounter;
    private Adversary testAdversary;

    @BeforeEach
    void setUp() {
        creator = createUserWithRole("run-creator", "run-creator@example.com", Role.USER);
        gm = createUserWithRole("run-gm", "run-gm@example.com", Role.USER);
        player = createUserWithRole("run-player", "run-player@example.com", Role.USER);
        outsider = createUserWithRole("run-outsider", "run-outsider@example.com", Role.USER);
        moderator = createUserWithRole("run-moderator", "run-moderator@example.com", Role.MODERATOR);

        creatorToken = tokenFor(creator);
        gmToken = tokenFor(gm);
        playerToken = tokenFor(player);
        outsiderToken = tokenFor(outsider);
        moderatorToken = tokenFor(moderator);

        testExpansion = expansionRepository.save(Expansion.builder().name("Core Rulebook").isPublished(true).build());

        testCampaign = campaignRepository.save(Campaign.builder()
                .name("Encounter Run Campaign")
                .creator(creator)
                .gameMasters(new HashSet<>())
                .players(new HashSet<>())
                .pendingCharacterSheets(new HashSet<>())
                .playerCharacters(new HashSet<>())
                .nonPlayerCharacters(new HashSet<>())
                .build());
        testCampaign.getGameMasters().add(gm);
        testCampaign.getPlayers().add(player);
        campaignRepository.save(testCampaign);

        testAdversary = adversaryRepository.save(Adversary.builder()
                .name("Goblin Scout")
                .expansion(testExpansion)
                .isOfficial(true)
                .isPublic(true)
                .createdBy(creator)
                .adversaryType(AdversaryType.STANDARD)
                .tier(1)
                .difficulty(11)
                .majorThreshold(5)
                .severeThreshold(10)
                .hitPointMax(6)
                .stressMax(3)
                .build());

        testEncounter = saveEncounterWithAdversary("Goblin Ambush", creator, testAdversary, "Archer A");
    }

    /**
     * Builds and saves an encounter with a single adversary instance, populating the parent's
     * in-memory collection before saving rather than saving the child through a separate
     * repository call. Within a {@code @Transactional} test, MockMvc requests share the test
     * method's persistence context, so an entity already managed there (like a field built in
     * {@code setUp}) is returned as-is from a later {@code findBy...} rather than re-queried --
     * populating the collection up front avoids that staleness entirely.
     */
    private Encounter saveEncounterWithAdversary(String name, User creator, Adversary adversary, String label) {
        EncounterAdversary instance = EncounterAdversary.builder()
                .adversary(adversary)
                .label(label)
                .displayOrder(0)
                .build();

        Encounter encounter = Encounter.builder()
                .name(name)
                .createdBy(creator)
                .isOfficial(false)
                .isPublic(false)
                .encounterAdversaries(new java.util.ArrayList<>(java.util.List.of(instance)))
                .build();
        instance.setEncounter(encounter);

        return encounterRepository.save(encounter);
    }

    private Feature createFeature(String name) {
        return featureRepository.save(Feature.builder()
                .name(name)
                .description("Test feature description")
                .featureType(FeatureType.ADVERSARY)
                .expansion(testExpansion)
                .isOfficial(false)
                .build());
    }

    private Experience createExperience(String description, int modifier) {
        return experienceRepository.save(Experience.builder()
                .description(description)
                .modifier(modifier)
                .createdBy(creator)
                .build());
    }

    private Environment createEnvironment(String name) {
        return environmentRepository.save(Environment.builder()
                .name(name)
                .tier(1)
                .environmentType(EnvironmentType.EXPLORATION)
                .difficulty(11)
                .isOfficial(true)
                .isPublic(true)
                .createdBy(creator)
                .expansion(testExpansion)
                .build());
    }

    // ==================== START RUN ====================

    @Test
    void startRun_AsEncounterCreator_Returns201AndPersists() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), null, creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.adversaries.length()").value(1))
                .andExpect(jsonPath("$.adversaries[0].label").value("Archer A"))
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(0));

        assertThat(encounterRunRepository.findAll()).hasSize(1);
    }

    @Test
    void startRun_NoCampaignId_StartsStandaloneRun() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), null, creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").doesNotExist());
    }

    @Test
    void startRun_WithCampaignId_TagsRun() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").value(testCampaign.getId()));
    }

    @Test
    void startRun_UserWithNoCampaignMembershipAtAll_CanStartAndPlayAStandaloneRun() throws Exception {
        // The regression this whole design exists to prevent: no campaign, no GM role, still works.
        User loneUser = createUserWithRole("run-lone-wolf", "run-lone-wolf@example.com", Role.USER);
        String loneToken = tokenFor(loneUser);

        Encounter loneEncounter = saveEncounterWithAdversary("Solo Bandit Fight", loneUser, testAdversary, null);

        String runId = mockMvc.perform(startRun(loneEncounter.getId(), null, loneToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.campaignId").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        Long id = objectMapper.readTree(runId).get("id").asLong();

        mockMvc.perform(patchAdversary(id, findInstanceId(id), 3, null, null, loneToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(3));
    }

    @Test
    void startRun_PrivateEncounterNotVisibleToCaller_Returns404() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), null, outsiderToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void startRun_UnknownEncounter_Returns404() throws Exception {
        mockMvc.perform(startRun(999999L, null, creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void startRun_UnknownCampaign_Returns404() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), 999999L, creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void startRun_TaggedToEndedCampaign_Returns400() throws Exception {
        testCampaign.endCampaign();
        campaignRepository.save(testCampaign);

        mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void startRun_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(post("/api/dh/encounters/{id}/runs", testEncounter.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void startRun_ThenEditingSourceEncounter_LeavesTheRunsSnapshotUnchanged() throws Exception {
        String body = mockMvc.perform(startRun(testEncounter.getId(), null, creatorToken))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        Long runId = objectMapper.readTree(body).get("id").asLong();

        // Edit the source encounter's adversary instance after the run has started.
        EncounterAdversary template = encounterAdversaryRepository.findByEncounterId(testEncounter.getId()).get(0);
        template.setLabel("Renamed After Run Started");
        encounterAdversaryRepository.save(template);

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].label").value("Archer A"));
    }

    // ==================== GET RUN — AUTHORIZATION MATRIX ====================

    @Test
    void getRun_AsOwner_Standalone_Returns200() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());
    }

    @Test
    void getRun_AsUnrelatedUser_Standalone_Returns403() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", outsiderToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getRun_AsModerator_Standalone_Returns200() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", moderatorToken)))
                .andExpect(status().isOk());
    }

    @Test
    void getRun_AsOwner_CampaignTagged_Returns200() throws Exception {
        Long runId = startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());
    }

    @Test
    void getRun_AsCampaignGameMaster_CampaignTagged_Returns200() throws Exception {
        Long runId = startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", gmToken)))
                .andExpect(status().isOk());
    }

    @Test
    void getRun_AsPlayer_CampaignTagged_Returns403() throws Exception {
        // Only GM-level access counts -- read-only sharing with players is explicitly out of
        // scope for this phase.
        Long runId = startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", playerToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getRun_AsUnrelatedUser_CampaignTagged_Returns403() throws Exception {
        Long runId = startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", outsiderToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getRun_AsModerator_CampaignTagged_Returns200() throws Exception {
        Long runId = startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", moderatorToken)))
                .andExpect(status().isOk());
    }

    @Test
    void getRun_UnknownRun_Returns404() throws Exception {
        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", 999999L)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getRun_ExpandsAdversaryStatBlock() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].adversary.name").value("Goblin Scout"));
    }

    @Test
    void getRun_AdversaryWithNoFeaturesOrExperiences_OmitsThemFromStatBlock() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].adversary.features").doesNotExist())
                .andExpect(jsonPath("$.adversaries[0].adversary.featureIds").doesNotExist())
                .andExpect(jsonPath("$.adversaries[0].adversary.experiences").doesNotExist())
                .andExpect(jsonPath("$.adversaries[0].adversary.experienceIds").doesNotExist());
    }

    @Test
    void getRun_IncludesAdversaryFeaturesAndExperiences_Returns200() throws Exception {
        // The whole reason this endpoint expands features/experiences: without them the GM has
        // thresholds and a weapon line but none of the abilities that let the adversary play
        // differently in a fight.
        Feature feature = createFeature("Relentless (3) - Passive");
        Experience experience = createExperience("Combat Expert", 2);
        testAdversary.setFeatures(new HashSet<>(Set.of(feature)));
        testAdversary.setExperiences(new HashSet<>(Set.of(experience)));
        adversaryRepository.save(testAdversary);

        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].adversary.features[0].name").value("Relentless (3) - Passive"))
                .andExpect(jsonPath("$.adversaries[0].adversary.featureIds[0]").value(feature.getId()))
                .andExpect(jsonPath("$.adversaries[0].adversary.experiences[0].description").value("Combat Expert"))
                .andExpect(jsonPath("$.adversaries[0].adversary.experienceIds[0]").value(experience.getId()));
    }

    @Test
    void getRun_EncounterWithoutEnvironment_EnvironmentIdDoesNotExist() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environmentId").doesNotExist());
    }

    @Test
    void getRun_EncounterWithEnvironment_ReturnsItsStatBlock() throws Exception {
        Environment environment = createEnvironment("Sunken Ruins");
        environment.getFeatures().add(featureRepository.save(Feature.builder()
                .name("Rising Water - Action").description("The water rises.")
                .featureType(FeatureType.OTHER).expansion(testExpansion).isOfficial(false).build()));
        testEncounter.setEnvironment(environment);
        encounterRepository.save(testEncounter);

        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environmentId").value(environment.getId()))
                .andExpect(jsonPath("$.environment.id").value(environment.getId()))
                .andExpect(jsonPath("$.environment.name").value("Sunken Ruins"))
                .andExpect(jsonPath("$.environment.features[0].name").value("Rising Water - Action"));
    }

    @Test
    void getRun_EnvironmentDeletedSince_StillReturnsItsStatBlock() throws Exception {
        Environment environment = createEnvironment("Sunken Ruins");
        testEncounter.setEnvironment(environment);
        encounterRepository.save(testEncounter);
        Long runId = startStandaloneRun();

        environment.softDelete();
        environmentRepository.save(environment);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.environment.name").value("Sunken Ruins"));
        mockMvc.perform(reset(runId, creatorToken))
                .andExpect(jsonPath("$.environment.name").value("Sunken Ruins"));
    }

    @Test
    void environment_IsKeptFromTheStartUntilAReset() throws Exception {
        Environment ruins = createEnvironment("Sunken Ruins");
        Environment bridge = createEnvironment("Rope Bridge");
        testEncounter.setEnvironment(ruins);
        encounterRepository.save(testEncounter);
        Long runId = startStandaloneRun();

        testEncounter.setEnvironment(bridge);
        encounterRepository.save(testEncounter);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.environmentId").value(ruins.getId()));
        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$[0].environmentId").value(ruins.getId()));
        mockMvc.perform(reset(runId, creatorToken))
                .andExpect(jsonPath("$.environmentId").value(bridge.getId()));
    }

    // ==================== ONE ACTIVE RUN PER ENCOUNTER ====================

    @Test
    void startRun_Twice_ReturnsTheSameRunWithItsMarks() throws Exception {
        Long runId = startStandaloneRun();
        mockMvc.perform(patchAdversary(runId, findInstanceId(runId), 3, null, null, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(startRun(testEncounter.getId(), null, creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(runId))
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(3));

        assertThat(encounterRunRepository.findAll()).hasSize(1);
    }

    @Test
    void startRun_SecondGameMasterStartsASharedEncounter_JoinsTheSameRun() throws Exception {
        testEncounter.setIsPublic(true);
        Long runId = startCampaignRun();

        mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), gmToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(runId))
                .andExpect(jsonPath("$.startedById").value(creator.getId()));
    }

    @Test
    void startRun_InCampaign_CallersStandaloneRunJoinsTheCampaign() throws Exception {
        Long runId = startStandaloneRun();

        assertThat(startCampaignRun()).isEqualTo(runId);

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", gmToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.campaignId").value(testCampaign.getId()));
    }

    @Test
    void startRun_InCampaign_LeavesAnotherUsersStandaloneRunAlone() throws Exception {
        testEncounter.setIsPublic(true);
        Long creatorsRun = startStandaloneRun();

        String body = mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), gmToken))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(body).get("id").asLong()).isNotEqualTo(creatorsRun);
        assertThat(encounterRunRepository.findById(creatorsRun).orElseThrow().getCampaign()).isNull();
    }

    @Test
    void startRun_TwoEncounters_BothStayActiveInTheCampaign() throws Exception {
        Encounter second = saveEncounterWithAdversary("Bandit Camp", creator, testAdversary, null);
        startCampaignRun();

        mockMvc.perform(startRun(second.getId(), testCampaign.getId(), creatorToken)).andExpect(status().isCreated());

        assertThat(encounterRunRepository.findByCampaignIdAndOptionalStatus(
                testCampaign.getId(), EncounterRunStatus.ACTIVE)).hasSize(2);
    }

    @Test
    void startRun_SameEncounterInTwoCampaigns_KeepsTheRunsSeparate() throws Exception {
        Campaign second = campaignRepository.save(Campaign.builder().name("Second Campaign").creator(creator).build());
        Long firstRun = startCampaignRun();

        mockMvc.perform(startRun(testEncounter.getId(), second.getId(), creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(not(firstRun.intValue())))
                .andExpect(jsonPath("$.campaignId").value(second.getId()));
    }

    @Test
    void startRun_AfterTheRunIsCompleted_StartsANewOne() throws Exception {
        Long firstRun = startStandaloneRun();
        completeRun(firstRun);

        assertThat(startStandaloneRun()).isNotEqualTo(firstRun);
    }

    @Test
    void startRun_TwoActiveRunsFromOlderData_ReturnsTheNewestAndListsBoth() throws Exception {
        saveActiveRun(testEncounter);
        Long newest = saveActiveRun(testEncounter);

        assertThat(startStandaloneRun()).isEqualTo(newest);

        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void startRun_InCampaign_AsPlayer_Returns403() throws Exception {
        testEncounter.setIsPublic(true);

        mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), playerToken))
                .andExpect(status().isForbidden());
    }

    // ==================== REOPEN ====================

    @Test
    void reopenRun_AsCampaignGameMaster_MakesItActiveWithItsMarks() throws Exception {
        Long runId = startCampaignRun();
        mockMvc.perform(patchAdversary(runId, findInstanceId(runId), 3, null, null, creatorToken))
                .andExpect(status().isOk());
        completeRun(runId);

        mockMvc.perform(reopen(runId, gmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.endedAt").doesNotExist())
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(3));
    }

    @Test
    void reopenRun_AnotherRunOfTheEncounterIsActiveThere_Returns400() throws Exception {
        Long finished = startCampaignRun();
        completeRun(finished);
        startCampaignRun();

        mockMvc.perform(reopen(finished, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void reopenRun_AnotherRunOfTheEncounterIsActiveElsewhere_Returns200() throws Exception {
        Long finished = startStandaloneRun();
        completeRun(finished);
        startCampaignRun();

        mockMvc.perform(reopen(finished, creatorToken)).andExpect(status().isOk());
    }

    @Test
    void reopenRun_EncounterDeleted_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        completeRun(runId);
        testEncounter.softDelete();

        mockMvc.perform(reopen(runId, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void reopenRun_AsUnrelatedUser_Returns403() throws Exception {
        Long runId = startStandaloneRun();
        completeRun(runId);

        mockMvc.perform(reopen(runId, outsiderToken)).andExpect(status().isForbidden());
    }

    @Test
    void reopenRun_UnknownRun_Returns404() throws Exception {
        mockMvc.perform(reopen(999999L, creatorToken)).andExpect(status().isNotFound());
    }

    // ==================== RESET ====================

    @Test
    void resetRun_SecondGameMasterOnAPrivateEncounter_KeepsTheRunAndClearsItsMarks() throws Exception {
        Long runId = startCampaignRun();
        Long oldInstanceId = findInstanceId(runId);
        mockMvc.perform(patchAdversary(runId, oldInstanceId, 3, 2, true, creatorToken)).andExpect(status().isOk());

        mockMvc.perform(reset(runId, gmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(runId))
                .andExpect(jsonPath("$.startedById").value(creator.getId()))
                .andExpect(jsonPath("$.campaignId").value(testCampaign.getId()))
                .andExpect(jsonPath("$.adversaries.length()").value(1))
                .andExpect(jsonPath("$.adversaries[0].id").isNumber())
                .andExpect(jsonPath("$.adversaries[0].label").value("Archer A"))
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(0))
                .andExpect(jsonPath("$.adversaries[0].stressMarked").value(0))
                .andExpect(jsonPath("$.adversaries[0].isDefeated").value(false));

        assertThat(encounterRunAdversaryRepository.findById(oldInstanceId)).isEmpty();
    }

    @Test
    void resetRun_CompletedRun_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        completeRun(runId);

        mockMvc.perform(reset(runId, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void resetRun_AsUnrelatedUser_Returns403() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(reset(runId, outsiderToken)).andExpect(status().isForbidden());
    }

    @Test
    void resetRun_UnknownRun_Returns404() throws Exception {
        mockMvc.perform(reset(999999L, creatorToken)).andExpect(status().isNotFound());
    }

    // ==================== LIST ====================

    @Test
    void listRuns_NamesAnotherGameMastersPrivateEncounter() throws Exception {
        startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .param("campaignId", testCampaign.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", gmToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].encounterName").value("Goblin Ambush"));
    }

    @Test
    void listRuns_LeavesOutRunsOfDeletedEncounters() throws Exception {
        completeRun(startCampaignRun());
        testEncounter.softDelete();

        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/dh/encounter-runs")
                        .param("campaignId", testCampaign.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listRuns_LoadsEveryRunsAdversariesTogether() {
        saveActiveRun(testEncounter);
        saveActiveRun(saveEncounterWithAdversary("Bandit Camp", creator, testAdversary, null));
        entityManager.flush();
        entityManager.clear();

        List<EncounterRun> runs = encounterRunRepository.findByStartedByIdAndOptionalStatus(creator.getId(), null);

        assertThat(runs).hasSize(2).allSatisfy(run -> {
            assertThat(Hibernate.isInitialized(run.getEncounterRunAdversaries())).isTrue();
            assertThat(run.getEncounterRunAdversaries())
                    .allMatch(instance -> Hibernate.isInitialized(instance.getAdversary()));
        });
    }

    @Test
    void listRuns_NoCampaignId_ReturnsCallersOwnRuns() throws Exception {
        startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].adversaries[0].adversary").doesNotExist());
    }

    @Test
    void listRuns_IncludesOnlyTheIdOfTheEnvironment() throws Exception {
        Environment environment = createEnvironment("Sunken Ruins");
        testEncounter.setEnvironment(environment);
        encounterRepository.save(testEncounter);
        startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].environmentId").value(environment.getId()))
                .andExpect(jsonPath("$[0].environment").doesNotExist());
    }

    @Test
    void listRuns_WithCampaignId_AsGameMaster_Returns200() throws Exception {
        startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .param("campaignId", testCampaign.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", gmToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void listRuns_WithCampaignId_AsUnrelatedUser_Returns403() throws Exception {
        startCampaignRun();

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .param("campaignId", testCampaign.getId().toString())
                        .cookie(new Cookie("AUTH_TOKEN", outsiderToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void listRuns_StatusFilter_ExcludesNonMatchingRuns() throws Exception {
        Long runId = startStandaloneRun();
        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .param("status", "ACTIVE")
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listRuns_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/api/dh/encounter-runs"))
                .andExpect(status().isUnauthorized());
    }

    // ==================== UPDATE ADVERSARY ====================

    @Test
    void updateRunAdversary_AsOwner_Returns200AndPersists() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversary(runId, instanceId, 4, 2, true, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(4))
                .andExpect(jsonPath("$.adversaries[0].stressMarked").value(2))
                .andExpect(jsonPath("$.adversaries[0].isDefeated").value(true));

        assertThat(encounterRunAdversaryRepository.findById(instanceId).orElseThrow().getHitPointsMarked())
                .isEqualTo(4);
    }

    @Test
    void updateRunAdversary_ClampsHitPointsMarkedToAdversaryMax() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversary(runId, instanceId, 99, null, null, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(6)); // testAdversary hitPointMax = 6
    }

    @Test
    void updateRunAdversary_AsUnrelatedUser_Returns403() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversary(runId, instanceId, 4, null, null, outsiderToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateRunAdversary_UnknownInstance_Returns404() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(patchAdversary(runId, 999999L, 4, null, null, creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void updateRunAdversary_OnCompletedRun_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());

        mockMvc.perform(patchAdversary(runId, instanceId, 4, null, null, creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateRunAdversary_NegativeHitPointsMarked_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversary(runId, instanceId, -1, null, null, creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateRunAdversary_NewInstance_TokensDefaultToZero() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].tokens").value(0));
    }

    @Test
    void updateRunAdversary_SetsTokens() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 5, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].tokens").value(5));
    }

    @Test
    void updateRunAdversary_TokensBackToZero() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 5, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 0, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].tokens").value(0));
    }

    @Test
    void updateRunAdversary_TokensNotClampedToAnyMax() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 99, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].tokens").value(99));
    }

    @Test
    void updateRunAdversary_NegativeTokens_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(patchAdversaryTokens(runId, instanceId, -1, creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateRunAdversary_OmittedTokens_LeavesExistingTokensUnchanged() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 5, creatorToken))
                .andExpect(status().isOk());

        // hitPointsMarked-only patch, tokens omitted entirely.
        mockMvc.perform(patchAdversary(runId, instanceId, 4, null, null, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].tokens").value(5));
    }

    @Test
    void listRuns_IncludesTokensEvenThoughAdversariesStayUnexpanded() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        mockMvc.perform(patchAdversaryTokens(runId, instanceId, 5, creatorToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/dh/encounter-runs")
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].adversaries[0].tokens").value(5));
    }

    // ==================== COMPLETE ====================

    @Test
    void completeRun_AsOwner_Returns200AndSetsCompleted() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.endedAt").exists());

        assertThat(encounterRunRepository.findById(runId).orElseThrow().getStatus())
                .isEqualTo(EncounterRunStatus.COMPLETED);
    }

    @Test
    void completeRun_AlreadyCompleted_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void completeRun_AsUnrelatedUser_Returns403() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", outsiderToken)))
                .andExpect(status().isForbidden());
    }

    // ==================== DELETE ====================

    @Test
    void deleteRun_AsOwner_Returns204AndRemoves() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(delete("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isNoContent());

        assertThat(encounterRunRepository.findById(runId)).isEmpty();
    }

    @Test
    void deleteRun_AsModerator_Returns204() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(delete("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", moderatorToken)))
                .andExpect(status().isNoContent());
    }

    @Test
    void deleteRun_AsUnrelatedUser_Returns403() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(delete("/api/dh/encounter-runs/{runId}", runId)
                        .cookie(new Cookie("AUTH_TOKEN", outsiderToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteRun_UnknownRun_Returns404() throws Exception {
        mockMvc.perform(delete("/api/dh/encounter-runs/{runId}", 999999L)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isNotFound());
    }

    // ==================== ADD AND REMOVE ADVERSARIES ====================

    @Test
    void addRunAdversary_AsCampaignGameMaster_GoesAtTheEndAndStaysThereOnEveryLoad() throws Exception {
        Long runId = startCampaignRun();
        Long firstId = findInstanceId(runId);
        Adversary wolf = createAdversary("Wolf", creator, true);

        mockMvc.perform(addAdversary(runId, wolf.getId(), 2, gmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries.length()").value(3))
                .andExpect(jsonPath("$.adversaries[0].id").value(firstId))
                .andExpect(jsonPath("$.adversaries[1].adversary.name").value("Wolf"));
        mockMvc.perform(patchAdversary(runId, firstId, 2, null, null, gmToken)).andExpect(status().isOk());

        entityManager.flush();
        entityManager.clear();
        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", gmToken)))
                .andExpect(jsonPath("$.adversaries[0].id").value(firstId))
                .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(2))
                .andExpect(jsonPath("$.adversaries[1].displayOrder").value(1))
                .andExpect(jsonPath("$.adversaries[2].displayOrder").value(2));
        assertThat(encounterAdversaryRepository.findByEncounterId(testEncounter.getId())).hasSize(1);
    }

    @Test
    void addRunAdversary_OwnPrivateAdversary_Returns200() throws Exception {
        Long runId = startStandaloneRun();
        Adversary own = createAdversary("Own Beast", creator, false);

        mockMvc.perform(addAdversary(runId, own.getId(), null, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries.length()").value(2));
    }

    @Test
    void addRunAdversary_AnotherUsersPrivateAdversary_Returns404() throws Exception {
        Long runId = startStandaloneRun();
        Adversary hidden = createAdversary("Secret Beast", outsider, false);

        mockMvc.perform(addAdversary(runId, hidden.getId(), null, creatorToken)).andExpect(status().isNotFound());
    }

    @Test
    void addRunAdversary_DeletedAdversary_Returns404() throws Exception {
        Long runId = startStandaloneRun();
        Adversary deleted = createAdversary("Gone Beast", creator, true);
        deleted.softDelete();
        adversaryRepository.save(deleted);

        mockMvc.perform(addAdversary(runId, deleted.getId(), null, creatorToken)).andExpect(status().isNotFound());
    }

    @Test
    void addRunAdversary_InvalidRequest_Returns400() throws Exception {
        Long runId = startStandaloneRun();

        for (String body : List.of("{}", "{\"adversaryId\": %d, \"count\": 0}", "{\"adversaryId\": %d, \"count\": 13}",
                "{\"adversaryId\": %d, \"tierOverride\": 5}")) {
            mockMvc.perform(post("/api/dh/encounter-runs/{runId}/adversaries", runId)
                            .cookie(new Cookie("AUTH_TOKEN", creatorToken))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body.formatted(testAdversary.getId())))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void addAndRemoveRunAdversary_WithoutGameMasterAccess_Return403() throws Exception {
        Long runId = startCampaignRun();
        Long instanceId = findInstanceId(runId);

        for (String token : List.of(playerToken, outsiderToken)) {
            mockMvc.perform(addAdversary(runId, testAdversary.getId(), null, token)).andExpect(status().isForbidden());
            mockMvc.perform(removeAdversary(runId, instanceId, token)).andExpect(status().isForbidden());
        }
    }

    @Test
    void addAndRemoveRunAdversary_CompletedRun_Return400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        completeRun(runId);

        mockMvc.perform(addAdversary(runId, testAdversary.getId(), null, creatorToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(removeAdversary(runId, instanceId, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void addAndRemoveRunAdversary_EndedCampaign_Return400() throws Exception {
        Long runId = startCampaignRun();
        Long instanceId = findInstanceId(runId);
        testCampaign.endCampaign();
        campaignRepository.save(testCampaign);

        mockMvc.perform(addAdversary(runId, testAdversary.getId(), null, creatorToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(removeAdversary(runId, instanceId, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void removeRunAdversary_TheLastOne_LeavesAnEmptyRunAndASecondTryReturns404() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(removeAdversary(runId, instanceId, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries.length()").value(0));
        mockMvc.perform(removeAdversary(runId, instanceId, creatorToken)).andExpect(status().isNotFound());

        entityManager.flush();
        entityManager.clear();
        assertThat(encounterRunAdversaryRepository.findById(instanceId)).isEmpty();
        assertThat(encounterAdversaryRepository.findByEncounterId(testEncounter.getId())).hasSize(1);
    }

    @Test
    void removeRunAdversary_InstanceOfAnotherRun_Returns404() throws Exception {
        Long runId = startStandaloneRun();
        Long otherRunId = saveActiveRun(testEncounter);

        mockMvc.perform(removeAdversary(runId, findInstanceId(otherRunId), creatorToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void resetRun_AfterAddingAndRemoving_GoesBackToTheEncounter() throws Exception {
        Long runId = startStandaloneRun();
        mockMvc.perform(removeAdversary(runId, findInstanceId(runId), creatorToken)).andExpect(status().isOk());
        Adversary wolf = createAdversary("Wolf", creator, true);
        mockMvc.perform(addAdversary(runId, wolf.getId(), 2, creatorToken)).andExpect(status().isOk());

        mockMvc.perform(reset(runId, creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries.length()").value(1))
                .andExpect(jsonPath("$.adversaries[0].adversaryId").value(testAdversary.getId()));
    }

    // ==================== SPOTLIGHTS ====================

    @Test
    void spotlightsTaken_CanBeMarkedAndUnmarked_AndLeaveEverythingElseAlone() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        mockMvc.perform(patchAdversary(runId, instanceId, 2, 1, null, creatorToken))
                .andExpect(jsonPath("$.adversaries[0].spotlightsTaken").value(0));

        for (int taken : new int[] {1, 2, 1}) {
            mockMvc.perform(patchAdversaryBody(runId, instanceId, "{\"spotlightsTaken\": " + taken + "}", creatorToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.adversaries[0].spotlightsTaken").value(taken))
                    .andExpect(jsonPath("$.adversaries[0].hitPointsMarked").value(2));
        }
        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$[0].adversaries[0].spotlightsTaken").value(1));
        mockMvc.perform(patchAdversaryBody(runId, instanceId, "{\"spotlightsTaken\": -1}", creatorToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void endGmTurn_ClearsEverySpotlightAndNothingElse() throws Exception {
        Long runId = startCampaignRun();
        mockMvc.perform(addAdversary(runId, testAdversary.getId(), 1, creatorToken));
        for (EncounterRunAdversary instance
                : encounterRunRepository.findById(runId).orElseThrow().getEncounterRunAdversaries()) {
            mockMvc.perform(patchAdversaryBody(runId, instance.getId(),
                    "{\"spotlightsTaken\": 2, \"tokens\": 1, \"stressMarked\": 1}", creatorToken));
        }

        mockMvc.perform(endGmTurn(runId, gmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[*].spotlightsTaken").value(contains(0, 0)))
                .andExpect(jsonPath("$.adversaries[*].tokens").value(contains(1, 1)))
                .andExpect(jsonPath("$.adversaries[*].stressMarked").value(contains(1, 1)))
                .andExpect(jsonPath("$.adversaries[0].adversary.name").value("Goblin Scout"));
        mockMvc.perform(endGmTurn(runId, gmToken)).andExpect(status().isOk());
    }

    @Test
    void endGmTurn_WithoutAccessOrInAFinishedOrUnknownRun_IsRefused() throws Exception {
        Long runId = startCampaignRun();

        mockMvc.perform(endGmTurn(runId, playerToken)).andExpect(status().isForbidden());
        mockMvc.perform(endGmTurn(999999L, creatorToken)).andExpect(status().isNotFound());
        completeRun(runId);
        mockMvc.perform(endGmTurn(runId, creatorToken)).andExpect(status().isBadRequest());
    }

    // ==================== CONDITIONS ====================

    @Test
    void addCondition_ByNameAndFromTheCatalogue_ShowsBothOnEveryLoad() throws Exception {
        Condition vulnerable = createCondition("Vulnerable");
        Long runId = startCampaignRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"  Knee-deep in <mud>  \"}", gmToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].conditions.length()").value(1))
                .andExpect(jsonPath("$.adversaries[0].conditions[0].name").value("Knee-deep in <mud>"))
                .andExpect(jsonPath("$.adversaries[0].conditions[0].conditionId").doesNotExist())
                .andExpect(jsonPath("$.adversaries[0].adversary.name").value("Goblin Scout"));
        mockMvc.perform(addCondition(runId, instanceId, "{\"conditionId\": " + vulnerable.getId() + "}", gmToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.adversaries[0].conditions.length()").value(2))
                .andExpect(jsonPath("$.adversaries[0].conditions[1].name").value("Vulnerable"))
                .andExpect(jsonPath("$.adversaries[0].conditions[1].conditionId").value(vulnerable.getId()));
        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$[0].adversaries[0].conditions.length()").value(2));
    }

    @Test
    void addCondition_Twice_KeepsOne() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"Hidden\"}", creatorToken));
        mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"hidden\"}", creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].conditions[*].name").value("Hidden"));
    }

    @Test
    void addCondition_NameOfOnlyAnEmoji_IsKept() throws Exception {
        Long runId = startStandaloneRun();

        mockMvc.perform(addCondition(runId, findInstanceId(runId), "{\"name\": \"\\ud83d\\udd25\"}", creatorToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.adversaries[0].conditions[0].name").value("\ud83d\udd25"));
    }

    @Test
    void addCondition_InvalidRequest_Returns400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        for (String body : List.of("{}", "{\"name\": \"  \"}", "{\"name\": \"\\u0000\"}", "{\"name\": \"\\u200b\"}",
                "{\"conditionId\": 1, \"name\": \"Hidden\"}", "{\"name\": \"" + "x".repeat(101) + "\"}")) {
            mockMvc.perform(addCondition(runId, instanceId, body, creatorToken)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void addCondition_UnknownOrDeletedCatalogueCondition_Returns404() throws Exception {
        Condition deleted = createCondition("Hexed");
        deleted.softDelete();
        conditionRepository.save(deleted);
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);

        for (Long conditionId : List.of(deleted.getId(), 999999L)) {
            mockMvc.perform(addCondition(runId, instanceId, "{\"conditionId\": " + conditionId + "}", creatorToken))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    void removeCondition_TakesOffOnlyThatOne_AndASecondTryChangesNothing() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        Long hiddenId = addedConditionId(runId, instanceId, "Hidden");
        addedConditionId(runId, instanceId, "Restrained");

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(removeCondition(runId, instanceId, hiddenId, creatorToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.adversaries[0].conditions.length()").value(1))
                    .andExpect(jsonPath("$.adversaries[0].conditions[0].name").value("Restrained"));
        }
    }

    @Test
    void removeCondition_OfAnotherAdversary_LeavesItThere() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        Long hiddenId = addedConditionId(runId, instanceId, "Hidden");
        mockMvc.perform(addAdversary(runId, testAdversary.getId(), 1, creatorToken));
        Long otherId = encounterRunRepository.findById(runId).orElseThrow()
                .getEncounterRunAdversaries().getLast().getId();

        mockMvc.perform(removeCondition(runId, otherId, hiddenId, creatorToken))
                .andExpect(jsonPath("$.adversaries[0].conditions.length()").value(1));
    }

    @Test
    void addAndRemoveCondition_WithoutGameMasterAccess_Return403() throws Exception {
        Long runId = startCampaignRun();
        Long instanceId = findInstanceId(runId);

        for (String token : List.of(playerToken, outsiderToken)) {
            mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"Hidden\"}", token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(removeCondition(runId, instanceId, 1L, token)).andExpect(status().isForbidden());
        }
    }

    @Test
    void addAndRemoveCondition_CompletedRun_Return400() throws Exception {
        Long runId = startStandaloneRun();
        Long instanceId = findInstanceId(runId);
        completeRun(runId);

        mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"Hidden\"}", creatorToken))
                .andExpect(status().isBadRequest());
        mockMvc.perform(removeCondition(runId, instanceId, 1L, creatorToken)).andExpect(status().isBadRequest());
    }

    @Test
    void conditions_GoWithTheirAdversaryAndOnReset() throws Exception {
        Long runId = startStandaloneRun();
        addedConditionId(runId, findInstanceId(runId), "Hidden");
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(reset(runId, creatorToken))
                .andExpect(jsonPath("$.adversaries[0].conditions").isEmpty());
        entityManager.clear();
        Long instanceId = findInstanceId(runId);
        addedConditionId(runId, instanceId, "Restrained");
        entityManager.clear();

        mockMvc.perform(removeAdversary(runId, instanceId, creatorToken)).andExpect(status().isOk());
        assertThat(runConditionRepository.findByRunIds(List.of(runId))).isEmpty();
    }

    @Test
    void listRuns_TakesAsManyQueriesForManyRunsAsForOne() throws Exception {
        saveActiveRunWithCondition(testEncounter);
        queriesToListRuns(); // A user's first request also saves when they were last seen.
        long forOne = queriesToListRuns();
        for (int i = 0; i < 4; i++) {
            saveActiveRunWithCondition(saveEncounterWithAdversary("Camp " + i, creator, testAdversary, null));
        }

        assertThat(queriesToListRuns()).isEqualTo(forOne);
    }

    // ==================== PARTY SIZE ====================

    @Test
    void partySize_IsKeptFromTheStartUntilAReset() throws Exception {
        testEncounter.setPartySize(4);
        encounterRepository.save(testEncounter);
        Long runId = startStandaloneRun();

        testEncounter.setPartySize(5);
        encounterRepository.save(testEncounter);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.partySize").value(4));
        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$[0].partySize").value(4));
        mockMvc.perform(reset(runId, creatorToken)).andExpect(jsonPath("$.partySize").value(5));
    }

    @Test
    void partySize_NeverSet_IsLeftOut() throws Exception {
        mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), creatorToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.partySize").doesNotExist());
    }

    // ==================== EXTRA DAMAGE ====================

    @Test
    void extraDamage_IsKeptFromTheStartUntilAReset() throws Exception {
        testEncounter.setAdjustmentBonusDamage(true);
        encounterRepository.save(testEncounter);
        Long runId = startStandaloneRun();

        testEncounter.setAdjustmentBonusDamage(false);
        encounterRepository.save(testEncounter);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get("/api/dh/encounter-runs/{runId}", runId).cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$.adjustmentBonusDamage").value(true));
        mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(jsonPath("$[0].adjustmentBonusDamage").value(true));
        mockMvc.perform(reset(runId, creatorToken))
                .andExpect(jsonPath("$.adjustmentBonusDamage").value(false));
    }

    // ==================== HELPER METHODS ====================

    private MockHttpServletRequestBuilder startRun(Long encounterId, Long campaignId, String token) throws Exception {
        CreateEncounterRunRequest request = CreateEncounterRunRequest.builder().campaignId(campaignId).build();
        return post("/api/dh/encounters/{id}/runs", encounterId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request));
    }

    private MockHttpServletRequestBuilder patchAdversary(
            Long runId, Long instanceId, Integer hitPoints, Integer stress, Boolean defeated, String token)
            throws Exception {
        UpdateEncounterRunAdversaryRequest request = UpdateEncounterRunAdversaryRequest.builder()
                .hitPointsMarked(hitPoints)
                .stressMarked(stress)
                .isDefeated(defeated)
                .build();
        return patch("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}", runId, instanceId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request));
    }

    private MockHttpServletRequestBuilder patchAdversaryTokens(
            Long runId, Long instanceId, Integer tokens, String token) throws Exception {
        UpdateEncounterRunAdversaryRequest request = UpdateEncounterRunAdversaryRequest.builder()
                .tokens(tokens)
                .build();
        return patch("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}", runId, instanceId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request));
    }

    private MockHttpServletRequestBuilder patchAdversaryBody(Long runId, Long instanceId, String body, String token) {
        return patch("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}", runId, instanceId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private MockHttpServletRequestBuilder endGmTurn(Long runId, String token) {
        return post("/api/dh/encounter-runs/{runId}/end-gm-turn", runId).cookie(new Cookie("AUTH_TOKEN", token));
    }

    private Long startStandaloneRun() throws Exception {
        String body = mockMvc.perform(startRun(testEncounter.getId(), null, creatorToken))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private Long startCampaignRun() throws Exception {
        String body = mockMvc.perform(startRun(testEncounter.getId(), testCampaign.getId(), creatorToken))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    /** Saves an active standalone run directly, past the service's one-active-run rule. */
    private Long saveActiveRun(Encounter encounter) {
        EncounterRun run = EncounterRun.builder()
                .encounter(encounter)
                .startedBy(creator)
                .status(EncounterRunStatus.ACTIVE)
                .startedAt(LocalDateTime.now())
                .build();
        run.getEncounterRunAdversaries().add(
                EncounterRunAdversary.builder().encounterRun(run).adversary(testAdversary).build());
        return encounterRunRepository.save(run).getId();
    }

    private Adversary createAdversary(String name, User owner, boolean isPublic) {
        return adversaryRepository.save(Adversary.builder()
                .name(name)
                .expansion(testExpansion)
                .isOfficial(false)
                .isPublic(isPublic)
                .createdBy(owner)
                .adversaryType(AdversaryType.STANDARD)
                .tier(1)
                .difficulty(12)
                .hitPointMax(4)
                .stressMax(2)
                .build());
    }

    private MockHttpServletRequestBuilder addAdversary(Long runId, Long adversaryId, Integer count, String token)
            throws Exception {
        AddEncounterRunAdversaryRequest request =
                AddEncounterRunAdversaryRequest.builder().adversaryId(adversaryId).count(count).build();
        return post("/api/dh/encounter-runs/{runId}/adversaries", runId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request));
    }

    private MockHttpServletRequestBuilder removeAdversary(Long runId, Long instanceId, String token) {
        return delete("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}", runId, instanceId)
                .cookie(new Cookie("AUTH_TOKEN", token));
    }

    private Condition createCondition(String name) {
        return conditionRepository.save(
                Condition.builder().name(name).expansion(testExpansion).isOfficial(true).build());
    }

    private MockHttpServletRequestBuilder addCondition(Long runId, Long instanceId, String body, String token) {
        return post("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}/conditions", runId, instanceId)
                .cookie(new Cookie("AUTH_TOKEN", token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private MockHttpServletRequestBuilder removeCondition(
            Long runId, Long instanceId, Long runConditionId, String token) {
        return delete("/api/dh/encounter-runs/{runId}/adversaries/{instanceId}/conditions/{runConditionId}",
                runId, instanceId, runConditionId).cookie(new Cookie("AUTH_TOKEN", token));
    }

    private Long addedConditionId(Long runId, Long instanceId, String name) throws Exception {
        mockMvc.perform(addCondition(runId, instanceId, "{\"name\": \"" + name + "\"}", creatorToken))
                .andExpect(status().isOk());
        return runConditionRepository.findByEncounterRunAdversaryId(instanceId).stream()
                .filter(condition -> name.equals(condition.getName()))
                .findFirst().orElseThrow().getId();
    }

    /** An active run in an environment of its own, with a catalogue condition of its own. */
    private void saveActiveRunWithCondition(Encounter encounter) {
        EncounterRun run = encounterRunRepository.findById(saveActiveRun(encounter)).orElseThrow();
        run.setEnvironment(createEnvironment("Scene of " + encounter.getName()));
        runConditionRepository.save(EncounterRunAdversaryCondition.builder()
                .encounterRunAdversary(run.getEncounterRunAdversaries().getFirst())
                .condition(createCondition("Condition in " + encounter.getName()))
                .build());
    }

    private long queriesToListRuns() throws Exception {
        entityManager.flush();
        entityManager.clear();
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(get("/api/dh/encounter-runs").cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].adversaries[0].conditions.length()").value(1));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    private void completeRun(Long runId) throws Exception {
        mockMvc.perform(post("/api/dh/encounter-runs/{runId}/complete", runId)
                        .cookie(new Cookie("AUTH_TOKEN", creatorToken)))
                .andExpect(status().isOk());
    }

    private MockHttpServletRequestBuilder reopen(Long runId, String token) {
        return post("/api/dh/encounter-runs/{runId}/reopen", runId).cookie(new Cookie("AUTH_TOKEN", token));
    }

    private MockHttpServletRequestBuilder reset(Long runId, String token) {
        return post("/api/dh/encounter-runs/{runId}/reset", runId).cookie(new Cookie("AUTH_TOKEN", token));
    }

    private Long findInstanceId(Long runId) {
        EncounterRun run = encounterRunRepository.findById(runId).orElseThrow();
        return run.getEncounterRunAdversaries().get(0).getId();
    }

    private User createUserWithRole(String username, String email, Role role) {
        return userRepository.save(User.builder().username(username).email(email).role(role).build());
    }

    private String tokenFor(User user) {
        String token = jwtTokenProvider.generateToken(user);
        storeTokenInDatabase(user.getId(), token);
        return token;
    }

    private void storeTokenInDatabase(Long userId, String token) {
        activeTokenRepository.save(ActiveToken.builder()
                .userId(userId)
                .tokenHash(jwtTokenProvider.hashToken(token))
                .deviceInfo("Test Device")
                .ipAddress("127.0.0.1")
                .issuedAt(LocalDateTime.now())
                .expiresAt(LocalDateTime.now().plusDays(30))
                .build());
    }
}
