package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.dto.dh.request.AddEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.request.AddEncounterRunConditionRequest;
import com.aboff.core.model.dto.dh.request.CreateEncounterRunRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.response.EncounterRunResponse;
import com.aboff.core.model.dto.dh.response.EnvironmentResponse;
import com.aboff.core.model.dto.dh.response.ExperienceResponse;
import com.aboff.core.model.dto.dh.response.FeatureResponse;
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
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.EncounterRunStatus;
import com.aboff.core.model.enums.EnvironmentType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.ConditionRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryConditionRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.core.Authentication;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for EncounterRunService.
 * <p>
 * Covers snapshot-on-start isolation from the source encounter, HP/Stress clamping, and the
 * full authorization matrix (owner / campaign GM / unrelated user / MODERATOR+, for both a
 * standalone and a campaign-tagged run) -- including an explicit regression test that a user
 * belonging to no campaign at all can start and mutate a standalone run, since that is the
 * entire reason this feature is designed campaign-free.
 * </p>
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EncounterRunServiceTest {

    @Mock
    private EncounterRunRepository encounterRunRepository;

    @Mock
    private EncounterRunAdversaryRepository encounterRunAdversaryRepository;

    @Mock
    private EncounterRepository encounterRepository;

    @Mock
    private CampaignRepository campaignRepository;

    @Mock
    private AdversaryRepository adversaryRepository;

    @Mock
    private ConditionRepository conditionRepository;

    @Mock
    private EncounterRunAdversaryConditionRepository runConditionRepository;

    @Mock
    private EncounterService encounterService;

    @Mock
    private CampaignService campaignService;

    @Mock
    private AdversaryService adversaryService;

    @Mock
    private EnvironmentService environmentService;

    @Mock
    private RoleHierarchyService roleHierarchyService;

    @Mock
    private ContentAccessService contentAccessService;

    @Mock
    private AuditLogger auditLogger;

    @Mock
    private Authentication authentication;

    @InjectMocks
    private EncounterRunResponseMapper responseMapper;

    private EncounterRunService encounterRunService;

    private User owner;
    private User outsider;
    private User moderator;
    private CustomUserDetails ownerDetails;
    private CustomUserDetails outsiderDetails;
    private CustomUserDetails moderatorDetails;
    private Encounter encounter;
    private Campaign campaign;

    @BeforeEach
    void setUp() {
        encounterRunService = new EncounterRunService(encounterRunRepository, encounterRunAdversaryRepository,
                encounterRepository, campaignRepository, adversaryRepository, conditionRepository,
                runConditionRepository, encounterService, campaignService, adversaryService, roleHierarchyService,
                responseMapper, auditLogger);

        owner = User.builder().id(1L).username("owner").role(Role.USER).build();
        outsider = User.builder().id(2L).username("outsider").role(Role.USER).build();
        moderator = User.builder().id(3L).username("moderator").role(Role.MODERATOR).build();

        ownerDetails = new CustomUserDetails(owner);
        outsiderDetails = new CustomUserDetails(outsider);
        moderatorDetails = new CustomUserDetails(moderator);

        encounter = Encounter.builder()
                .id(10L)
                .name("Goblin Ambush")
                .createdBy(owner)
                .isOfficial(false)
                .isPublic(false)
                .encounterAdversaries(new ArrayList<>())
                .build();

        campaign = Campaign.builder()
                .id(20L)
                .name("The Hollow Road")
                .creator(owner)
                .gameMasters(new HashSet<>())
                .build();

        when(encounterRepository.findActiveByIdForUpdate(10L)).thenReturn(Optional.of(encounter));
        when(campaignRepository.findActiveById(20L)).thenReturn(Optional.of(campaign));
        when(encounterRunRepository.findEncounterIdByRunId(any())).thenReturn(Optional.of(10L));
        when(encounterRunRepository.save(any(EncounterRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(encounterRunAdversaryRepository.save(any(EncounterRunAdversary.class))).thenAnswer(inv -> inv.getArgument(0));
        // Default every adversary to visible; the redaction gate itself is covered by a
        // dedicated test below.
        when(contentAccessService.mayView(any(), any())).thenReturn(true);
    }

    private void authAs(CustomUserDetails userDetails) {
        when(authentication.getPrincipal()).thenReturn(userDetails);
    }

    private Adversary testAdversary(Long id) {
        return Adversary.builder()
                .id(id)
                .name("Goblin Scout " + id)
                .tier(1)
                .adversaryType(AdversaryType.STANDARD)
                .difficulty(11)
                .majorThreshold(5)
                .severeThreshold(10)
                .hitPointMax(6)
                .stressMax(3)
                .isOfficial(true)
                .isPublic(true)
                .createdBy(owner)
                .build();
    }

    private Environment testEnvironment(Long id) {
        return Environment.builder().id(id).name("Environment " + id)
                .tier(1).environmentType(EnvironmentType.EXPLORATION).build();
    }

    private EncounterAdversary addInstance(Long adversaryId, String label, Integer tierOverride, int displayOrder) {
        EncounterAdversary instance = EncounterAdversary.builder()
                .encounter(encounter)
                .adversary(testAdversary(adversaryId))
                .label(label)
                .tierOverride(tierOverride)
                .displayOrder(displayOrder)
                .build();
        encounter.getEncounterAdversaries().add(instance);
        return instance;
    }

    private EncounterRun activeRun(User startedBy, Campaign runCampaign, EncounterRunAdversary... instances) {
        EncounterRun run = EncounterRun.builder()
                .id(100L)
                .encounter(encounter)
                .campaign(runCampaign)
                .startedBy(startedBy)
                .status(EncounterRunStatus.ACTIVE)
                .encounterRunAdversaries(new ArrayList<>(List.of(instances)))
                .build();
        for (EncounterRunAdversary instance : instances) {
            instance.setEncounterRun(run);
        }
        return run;
    }

    private EncounterRunAdversary runInstance(Long id, Adversary adversary, int hp, int stress, int displayOrder) {
        return EncounterRunAdversary.builder()
                .id(id)
                .adversary(adversary)
                .hitPointsMarked(hp)
                .stressMarked(stress)
                .isDefeated(false)
                .displayOrder(displayOrder)
                .build();
    }

    // ==================== START RUN / SNAPSHOTTING ====================

    @Test
    void startRun_SnapshotsEachSourceInstance() {
        authAs(ownerDetails);
        addInstance(50L, "Archer A", null, 0);
        addInstance(51L, "Archer B", 3, 1);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getAdversaries()).hasSize(2);
    }

    @Test
    void startRun_CopiesLabelAndTierOverrideFromTemplate() {
        authAs(ownerDetails);
        addInstance(50L, "Archer A", 3, 0);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getAdversaries().get(0).getLabel()).isEqualTo("Archer A");
        assertThat(response.getAdversaries().get(0).getTierOverride()).isEqualTo(3);
    }

    @Test
    void startRun_NewInstancesStartAtZeroHitPointsAndStressNotDefeated() {
        authAs(ownerDetails);
        addInstance(50L, "Archer A", null, 0);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        EncounterRunResponse.EncounterRunAdversaryResponse instance = response.getAdversaries().get(0);
        assertThat(instance.getHitPointsMarked()).isZero();
        assertThat(instance.getStressMarked()).isZero();
        assertThat(instance.getIsDefeated()).isFalse();
        // A Pool (Hope & Fear) or any other token-driven feature is empty when the scene begins.
        assertThat(instance.getTokens()).isZero();
    }

    @Test
    void startRun_SnapshotsFieldsIndependentlyOfTheSourceEncounter() {
        // This is the whole reason snapshots exist: editing the source encounter mid-run must
        // not corrupt a run already in progress.
        authAs(ownerDetails);
        EncounterAdversary template = addInstance(50L, "Archer A", null, 0);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        // Simulate the GM editing the saved encounter after the run has started.
        template.setLabel("Renamed After Run Started");
        template.setTierOverride(4);

        assertThat(response.getAdversaries().get(0).getLabel()).isEqualTo("Archer A");
        assertThat(response.getAdversaries().get(0).getTierOverride()).isNull();
    }

    @Test
    void startRun_PreservesDisplayOrderFromSource() {
        authAs(ownerDetails);
        addInstance(50L, "Archer A", null, 0);
        addInstance(51L, "Archer B", null, 1);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getAdversaries().get(0).getDisplayOrder()).isZero();
        assertThat(response.getAdversaries().get(1).getDisplayOrder()).isEqualTo(1);
    }

    @Test
    void startRun_NoRequestBody_StartsStandaloneRun() {
        authAs(ownerDetails);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getCampaignId()).isNull();
    }

    @Test
    void startRun_NullCampaignIdInRequest_StartsStandaloneRun() {
        authAs(ownerDetails);

        EncounterRunResponse response = encounterRunService.startRun(
                10L, CreateEncounterRunRequest.builder().build(), authentication);

        assertThat(response.getCampaignId()).isNull();
    }

    @Test
    void startRun_WithCampaignId_TagsTheRun() {
        authAs(ownerDetails);

        EncounterRunResponse response = encounterRunService.startRun(
                10L, CreateEncounterRunRequest.builder().campaignId(20L).build(), authentication);

        assertThat(response.getCampaignId()).isEqualTo(20L);
    }

    @Test
    void startRun_SetsStatusActive() {
        authAs(ownerDetails);

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getStatus()).isEqualTo(EncounterRunStatus.ACTIVE);
    }

    @Test
    void startRun_UnknownEncounter_Throws() {
        when(encounterRepository.findActiveByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.startRun(999L, null, authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void startRun_UnknownCampaign_Throws() {
        authAs(ownerDetails);
        when(campaignRepository.findActiveById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.startRun(
                10L, CreateEncounterRunRequest.builder().campaignId(999L).build(), authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void startRun_WithoutViewPermissionOnEncounter_Throws() {
        authAs(outsiderDetails);
        doThrow(new InsufficientPermissionsException("nope"))
                .when(encounterService).validateViewPermission(any(), any());

        assertThatThrownBy(() -> encounterRunService.startRun(10L, null, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);

        verify(encounterRunRepository, never()).save(any());
    }

    @Test
    void startRun_TaggedToEndedCampaign_Throws() {
        authAs(ownerDetails);
        doThrow(new IllegalStateException("Cannot start an encounter run for an ended campaign"))
                .when(campaignService).validateNotEnded(any(), anyString());

        assertThatThrownBy(() -> encounterRunService.startRun(
                10L, CreateEncounterRunRequest.builder().campaignId(20L).build(), authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void startRun_AuditsTheStart() {
        authAs(ownerDetails);

        encounterRunService.startRun(10L, null, authentication);

        verify(auditLogger).log(eq(com.aboff.core.model.enums.AuditAction.ENCOUNTER_RUN_STARTED), any(), anyString());
    }

    // ==================== AUTHORIZATION MATRIX ====================

    @Test
    void getRun_AsOwner_Standalone_Returns() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void getRun_AsOwner_Standalone_NeverConsultsCampaignService() {
        // Regression guard: a user belonging to no campaign at all must be able to access a
        // standalone run without any campaign lookup happening.
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        encounterRunService.getRun(100L, authentication);

        verifyNoInteractions(campaignService);
    }

    @Test
    void getRun_AsUnrelatedUser_Standalone_Throws() {
        authAs(outsiderDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.getRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    @Test
    void getRun_AsModerator_Standalone_Returns() {
        authAs(moderatorDetails);
        when(roleHierarchyService.hasModeratorOrHigher(moderatorDetails)).thenReturn(true);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void getRun_AsOwner_CampaignTagged_Returns() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void getRun_AsCampaignGameMaster_CampaignTagged_Returns() {
        User gm = User.builder().id(4L).username("gm").role(Role.USER).build();
        CustomUserDetails gmDetails = new CustomUserDetails(gm);
        authAs(gmDetails);
        when(campaignService.hasGameMasterAccess(campaign, authentication)).thenReturn(true);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void getRun_AsUnrelatedUser_CampaignTagged_Throws() {
        authAs(outsiderDetails);
        when(campaignService.hasGameMasterAccess(campaign, authentication)).thenReturn(false);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.getRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    @Test
    void getRun_AsModerator_CampaignTagged_Returns() {
        authAs(moderatorDetails);
        when(roleHierarchyService.hasModeratorOrHigher(moderatorDetails)).thenReturn(true);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void getRun_UnknownRun_Throws() {
        when(encounterRunRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.getRun(999L, authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void getRun_ExpandsAdversaryStatBlocks() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getAdversaries().get(0).getAdversary()).isNotNull();
        assertThat(response.getAdversaries().get(0).getAdversary().getName()).isEqualTo(adversary.getName());
    }

    @Test
    void getRun_AdversaryGatedNonSrd_ReturnsRedactedStatBlockStub() {
        // A run is visible to any GM tagged to its campaign or any MODERATOR (see the class
        // javadoc), neither of which implies ADMIN/OWNER or an SRD grant, so a licensing-gated
        // adversary must still redact here even though the caller can see the run itself.
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        adversary.setIsOfficial(true);
        adversary.setSrd(false);
        adversary.setExpansion(Expansion.builder().id(9L).name("Hope & Fear").build());
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(contentAccessService.mayView(true, false)).thenReturn(false);

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        var statBlock = response.getAdversaries().get(0).getAdversary();
        assertThat(statBlock.getRestricted()).isTrue();
        assertThat(statBlock.getId()).isEqualTo(50L);
        assertThat(statBlock.getExpansionName()).isEqualTo("Hope & Fear");
        assertThat(statBlock.getName()).isNull();
        assertThat(statBlock.getDescription()).isNull();
        assertThat(statBlock.getFeatures()).isNull();
        assertThat(statBlock.getExperiences()).isNull();
        verify(adversaryService, never()).toFeatureResponses(any(), any());
        verify(adversaryService, never()).toExperienceResponses(any());
    }

    @Test
    void getRun_IncludesAdversaryFeaturesAndExperiences() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        Feature feature = Feature.builder().id(1L).name("Relentless (3) - Passive").featureType(FeatureType.ADVERSARY).build();
        Experience experience = Experience.builder().id(2L).description("Combat Expert").modifier(2).build();
        Adversary withFeature = testAdversary(50L);
        withFeature.setFeatures(new HashSet<>(Set.of(feature)));
        Adversary withExperience = testAdversary(50L);
        withExperience.setExperiences(new HashSet<>(Set.of(experience)));
        when(adversaryRepository.findAllByIdInWithFeatures(List.of(50L))).thenReturn(List.of(withFeature));
        when(adversaryRepository.findAllByIdInWithExperiences(List.of(50L))).thenReturn(List.of(withExperience));

        FeatureResponse featureResponse = FeatureResponse.builder().id(1L).name("Relentless (3) - Passive").build();
        ExperienceResponse experienceResponse = ExperienceResponse.builder().id(2L).description("Combat Expert").modifier(2).build();
        when(adversaryService.toFeatureResponses(Set.of(feature), Set.of())).thenReturn(Set.of(featureResponse));
        when(adversaryService.toExperienceResponses(Set.of(experience))).thenReturn(Set.of(experienceResponse));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        var statBlock = response.getAdversaries().get(0).getAdversary();
        assertThat(statBlock.getFeatures()).containsExactly(featureResponse);
        assertThat(statBlock.getFeatureIds()).containsExactly(1L);
        assertThat(statBlock.getExperiences()).containsExactly(experienceResponse);
        assertThat(statBlock.getExperienceIds()).containsExactly(2L);
    }

    @Test
    void getRun_AdversaryWithNoFeaturesOrExperiences_OmitsThemFromStatBlock() {
        // Batch-load queries default (via Mockito's unstubbed-collection behavior) to empty
        // lists, matching an adversary with no features/experiences at all.
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        var statBlock = response.getAdversaries().get(0).getAdversary();
        assertThat(statBlock.getFeatures()).isNull();
        assertThat(statBlock.getFeatureIds()).isNull();
        assertThat(statBlock.getExperiences()).isNull();
        assertThat(statBlock.getExperienceIds()).isNull();
        verify(adversaryService, never()).toFeatureResponses(any(), any());
        verify(adversaryService, never()).toExperienceResponses(any());
    }

    @Test
    void getRun_BatchLoadsFeaturesOncePerDistinctAdversaryNotPerInstance() {
        // A run holding multiple instances of the same adversary must load its features once,
        // not once per instance -- the whole point of the batching.
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null,
                runInstance(200L, adversary, 0, 0, 0),
                runInstance(201L, adversary, 0, 0, 1),
                runInstance(202L, adversary, 0, 0, 2));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        encounterRunService.getRun(100L, authentication);

        verify(adversaryRepository, times(1)).findAllByIdInWithFeatures(List.of(50L));
        verify(adversaryRepository, times(1)).findAllByIdInWithExperiences(List.of(50L));
    }

    @Test
    void getRun_WithoutEnvironment_EnvironmentIdIsNull() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getEnvironmentId()).isNull();
    }

    @Test
    void getRun_ReadsTheEnvironmentFromTheRun() {
        authAs(ownerDetails);
        Environment environment = testEnvironment(30L);
        EnvironmentResponse statBlock = EnvironmentResponse.builder().id(30L).name("Sunken Ruins").build();
        when(environmentService.toResponse(environment, Set.of("features"))).thenReturn(statBlock);
        EncounterRun run = activeRun(owner, null);
        run.setEnvironment(environment);
        encounter.setEnvironment(testEnvironment(31L));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.getRun(100L, authentication);

        assertThat(response.getEnvironmentId()).isEqualTo(30L);
        assertThat(response.getEnvironment()).isSameAs(statBlock);
    }

    @Test
    void startAndResetRun_CopyTheEnvironment() {
        authAs(ownerDetails);
        encounter.setEnvironment(testEnvironment(30L));

        assertThat(encounterRunService.startRun(10L, null, authentication).getEnvironmentId()).isEqualTo(30L);

        loadable(activeRun(owner, null));
        assertThat(encounterRunService.resetRun(100L, authentication).getEnvironmentId()).isEqualTo(30L);
    }

    // ==================== UPDATE RUN ADVERSARY ====================

    @Test
    void updateRunAdversary_SetsHitPointsMarked() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(4).build(), authentication);

        assertThat(response.getAdversaries().get(0).getHitPointsMarked()).isEqualTo(4);
    }

    @Test
    void updateRunAdversary_ClampsHitPointsMarkedToAdversaryMax() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L); // hitPointMax = 6
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(99).build(), authentication);

        assertThat(response.getAdversaries().get(0).getHitPointsMarked()).isEqualTo(6);
    }

    @Test
    void updateRunAdversary_ClampsStressMarkedToAdversaryMax() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L); // stressMax = 3
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().stressMarked(99).build(), authentication);

        assertThat(response.getAdversaries().get(0).getStressMarked()).isEqualTo(3);
    }

    @Test
    void updateRunAdversary_SetsTokens() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().tokens(5).build(), authentication);

        assertThat(response.getAdversaries().get(0).getTokens()).isEqualTo(5);
    }

    @Test
    void updateRunAdversary_TokensBackToZero() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        instance.setTokens(5);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().tokens(0).build(), authentication);

        assertThat(response.getAdversaries().get(0).getTokens()).isZero();
    }

    @Test
    void updateRunAdversary_TokensNotClampedToAnyMax() {
        // Unlike hitPointsMarked/stressMarked, tokens has no adversary-derived ceiling -- a Pool
        // (Hope & Fear) can hold any number.
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().tokens(99).build(), authentication);

        assertThat(response.getAdversaries().get(0).getTokens()).isEqualTo(99);
    }

    @Test
    void updateRunAdversary_NegativeTokens_ClampsToZero() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        instance.setTokens(3);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().tokens(-5).build(), authentication);

        assertThat(response.getAdversaries().get(0).getTokens()).isZero();
    }

    @Test
    void updateRunAdversary_NegativeValue_ClampsToZero() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 4, 2, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(-5).build(), authentication);

        assertThat(response.getAdversaries().get(0).getHitPointsMarked()).isZero();
    }

    @Test
    void updateRunAdversary_SetsIsDefeated() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().isDefeated(true).build(), authentication);

        assertThat(response.getAdversaries().get(0).getIsDefeated()).isTrue();
    }

    @Test
    void updateRunAdversary_KeepsNoteAsTyped() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L,
                UpdateEncounterRunAdversaryRequest.builder().note("HP < 5 & <secret door>\r\n").build(),
                authentication);

        assertThat(response.getAdversaries().get(0).getNote()).isEqualTo("HP < 5 & <secret door>\n");
    }

    @Test
    void updateRunAdversary_NullFields_LeavesExistingStateUnchanged() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 3, 1, 0);
        instance.setNote("Existing note");
        instance.setTokens(2);
        EncounterRun run = activeRun(owner, null, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        EncounterRunResponse response = encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().build(), authentication);

        EncounterRunResponse.EncounterRunAdversaryResponse updated = response.getAdversaries().get(0);
        assertThat(updated.getHitPointsMarked()).isEqualTo(3);
        assertThat(updated.getStressMarked()).isEqualTo(1);
        assertThat(updated.getNote()).isEqualTo("Existing note");
        assertThat(updated.getTokens()).isEqualTo(2);
    }

    @Test
    void updateRunAdversary_UnknownRun_Throws() {
        when(encounterRunRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                999L, 200L, UpdateEncounterRunAdversaryRequest.builder().build(), authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void updateRunAdversary_UnknownInstance_Throws() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        when(encounterRunAdversaryRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                100L, 999L, UpdateEncounterRunAdversaryRequest.builder().build(), authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void updateRunAdversary_InstanceBelongsToDifferentRun_Throws() {
        authAs(ownerDetails);

        EncounterRun requestedRun = EncounterRun.builder()
                .id(100L).encounter(encounter).startedBy(owner).status(EncounterRunStatus.ACTIVE)
                .encounterRunAdversaries(new ArrayList<>())
                .build();
        EncounterRun differentRun = EncounterRun.builder()
                .id(999L).encounter(encounter).startedBy(owner).status(EncounterRunStatus.ACTIVE)
                .encounterRunAdversaries(new ArrayList<>())
                .build();
        EncounterRunAdversary instance = runInstance(200L, testAdversary(50L), 0, 0, 0);
        instance.setEncounterRun(differentRun);

        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(requestedRun));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().build(), authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void updateRunAdversary_OnCompletedRun_Throws() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, null, instance);
        run.setStatus(EncounterRunStatus.COMPLETED);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(1).build(), authentication))
                .isInstanceOf(IllegalStateException.class);

        verify(encounterRunAdversaryRepository, never()).save(any());
    }

    @Test
    void updateRunAdversary_TaggedToEndedCampaign_Throws() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRunAdversary instance = runInstance(200L, adversary, 0, 0, 0);
        EncounterRun run = activeRun(owner, campaign, instance);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        doThrow(new IllegalStateException("Cannot update encounter run adversaries for an ended campaign"))
                .when(campaignService).validateNotEnded(any(), anyString());

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(1).build(), authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void updateRunAdversary_WithoutAccess_Throws() {
        authAs(outsiderDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.updateRunAdversary(
                100L, 200L, UpdateEncounterRunAdversaryRequest.builder().build(), authentication))
                .isInstanceOf(InsufficientPermissionsException.class);

        verify(encounterRunAdversaryRepository, never()).findByIdForUpdate(any());
    }

    // ==================== COMPLETE ====================

    @Test
    void completeRun_SetsStatusCompletedAndEndedAt() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.completeRun(100L, authentication);

        assertThat(response.getStatus()).isEqualTo(EncounterRunStatus.COMPLETED);
        assertThat(response.getEndedAt()).isNotNull();
    }

    @Test
    void completeRun_AlreadyCompleted_Throws() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        run.setStatus(EncounterRunStatus.COMPLETED);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.completeRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void completeRun_WithoutAccess_Throws() {
        authAs(outsiderDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.completeRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    @Test
    void completeRun_TaggedToEndedCampaign_Throws() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        doThrow(new IllegalStateException("Cannot complete encounter runs for an ended campaign"))
                .when(campaignService).validateNotEnded(any(), anyString());

        assertThatThrownBy(() -> encounterRunService.completeRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    // ==================== DELETE ====================

    @Test
    void deleteRun_DeletesTheEntity() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        encounterRunService.deleteRun(100L, authentication);

        verify(encounterRunRepository).delete(run);
    }

    @Test
    void deleteRun_AllowedEvenWhenTaggedCampaignHasEnded() {
        // Discarding is cleanup, not play -- matches CountdownService#deleteCountdown and
        // CampaignService#removeCharacterSheet, neither of which calls validateNotEnded.
        authAs(ownerDetails);
        campaign.endCampaign();
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        encounterRunService.deleteRun(100L, authentication);

        verify(campaignService, never()).validateNotEnded(any(), anyString());
        verify(encounterRunRepository).delete(run);
    }

    @Test
    void deleteRun_WithoutAccess_DoesNotDelete() {
        authAs(outsiderDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        assertThatThrownBy(() -> encounterRunService.deleteRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);

        verify(encounterRunRepository, never()).delete(any());
    }

    @Test
    void deleteRun_UnknownRun_Throws() {
        when(encounterRunRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.deleteRun(999L, authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    // ==================== ONE ACTIVE RUN PER ENCOUNTER ====================

    private static final CreateEncounterRunRequest IN_CAMPAIGN =
            CreateEncounterRunRequest.builder().campaignId(20L).build();

    @Test
    void startRun_Standalone_ReturnsTheCallersActiveRun() {
        authAs(ownerDetails);
        when(encounterRunRepository.findActiveStandalone(10L, 1L)).thenReturn(List.of(activeRun(owner, null)));

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getId()).isEqualTo(100L);
        verify(encounterRunRepository, never()).save(any());
    }

    @Test
    void startRun_InCampaign_ReturnsTheActiveRunAnotherGameMasterStarted() {
        authAs(ownerDetails);
        when(encounterRunRepository.findActiveInCampaign(10L, 20L)).thenReturn(List.of(activeRun(outsider, campaign)));

        EncounterRunResponse response = encounterRunService.startRun(10L, IN_CAMPAIGN, authentication);

        assertThat(response.getId()).isEqualTo(100L);
        assertThat(response.getStartedById()).isEqualTo(2L);
        verify(encounterRunRepository, never()).save(any());
    }

    @Test
    void startRun_InCampaign_PrefersTheCampaignsRunOverTheCallersStandaloneRun() {
        authAs(ownerDetails);
        EncounterRun standalone = EncounterRun.builder().id(101L).encounter(encounter).startedBy(owner)
                .status(EncounterRunStatus.ACTIVE).build();
        when(encounterRunRepository.findActiveInCampaign(10L, 20L)).thenReturn(List.of(activeRun(owner, campaign)));
        when(encounterRunRepository.findActiveStandalone(10L, 1L)).thenReturn(List.of(standalone));

        EncounterRunResponse response = encounterRunService.startRun(10L, IN_CAMPAIGN, authentication);

        assertThat(response.getId()).isEqualTo(100L);
        assertThat(standalone.getCampaign()).isNull();
    }

    @Test
    void startRun_InCampaign_CallersStandaloneRunJoinsTheCampaign() {
        authAs(ownerDetails);
        when(encounterRunRepository.findActiveStandalone(10L, 1L)).thenReturn(List.of(activeRun(owner, null)));

        EncounterRunResponse response = encounterRunService.startRun(10L, IN_CAMPAIGN, authentication);

        assertThat(response.getId()).isEqualTo(100L);
        assertThat(response.getCampaignId()).isEqualTo(20L);
        verify(auditLogger).log(eq(AuditAction.ENCOUNTER_RUN_JOINED_CAMPAIGN), any(), anyString());
    }

    @Test
    void startRun_SeveralActiveRunsInOnePlace_ReturnsTheNewest() {
        authAs(ownerDetails);
        EncounterRun older = EncounterRun.builder().id(99L).encounter(encounter).startedBy(owner)
                .status(EncounterRunStatus.ACTIVE).build();
        when(encounterRunRepository.findActiveStandalone(10L, 1L)).thenReturn(List.of(activeRun(owner, null), older));

        EncounterRunResponse response = encounterRunService.startRun(10L, null, authentication);

        assertThat(response.getId()).isEqualTo(100L);
    }

    @Test
    void startRun_InCampaign_NotItsGameMaster_Throws() {
        authAs(outsiderDetails);
        doThrow(new InsufficientPermissionsException("nope"))
                .when(campaignService).validateGameMasterAccess(eq(campaign), any(), anyString());

        assertThatThrownBy(() -> encounterRunService.startRun(10L, IN_CAMPAIGN, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);

        verify(encounterRunRepository, never()).save(any());
    }

    // ==================== REOPEN ====================

    private EncounterRun completedRun(Campaign runCampaign, EncounterRunAdversary... instances) {
        EncounterRun run = activeRun(owner, runCampaign, instances);
        run.setStatus(EncounterRunStatus.COMPLETED);
        run.setEndedAt(LocalDateTime.now());
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        return run;
    }

    @Test
    void reopenRun_MakesTheRunActiveAndKeepsItsMarks() {
        authAs(ownerDetails);
        completedRun(null, runInstance(200L, testAdversary(50L), 4, 2, 0));

        EncounterRunResponse response = encounterRunService.reopenRun(100L, authentication);

        assertThat(response.getStatus()).isEqualTo(EncounterRunStatus.ACTIVE);
        assertThat(response.getEndedAt()).isNull();
        assertThat(response.getAdversaries().get(0).getHitPointsMarked()).isEqualTo(4);
        verify(auditLogger).log(eq(AuditAction.ENCOUNTER_RUN_REOPENED), any(), anyString());
    }

    @Test
    void reopenRun_AlreadyActive_Throws() {
        authAs(ownerDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reopenRun_CampaignHasAnotherActiveRunOfTheEncounter_Throws() {
        authAs(ownerDetails);
        EncounterRun run = completedRun(campaign);
        when(encounterRunRepository.findActiveInCampaign(10L, 20L)).thenReturn(List.of(new EncounterRun()));

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);

        assertThat(run.getStatus()).isEqualTo(EncounterRunStatus.COMPLETED);
    }

    @Test
    void reopenRun_StandaloneByModerator_ChecksTheStartersRunsNotTheModerators() {
        authAs(moderatorDetails);
        when(roleHierarchyService.hasModeratorOrHigher(moderatorDetails)).thenReturn(true);
        completedRun(null);
        when(encounterRunRepository.findActiveStandalone(10L, 1L)).thenReturn(List.of(new EncounterRun()));

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reopenRun_EncounterDeleted_Throws() {
        authAs(ownerDetails);
        completedRun(null);
        encounter.softDelete();

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reopenRun_CampaignEnded_Throws() {
        authAs(ownerDetails);
        completedRun(campaign);
        doThrow(new IllegalStateException("ended")).when(campaignService).validateNotEnded(eq(campaign), anyString());

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void reopenRun_WithoutAccess_Throws() {
        authAs(outsiderDetails);
        completedRun(null);

        assertThatThrownBy(() -> encounterRunService.reopenRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    // ==================== RESET ====================

    @Test
    void resetRun_CopiesTheEncountersAdversariesAgain() {
        authAs(ownerDetails);
        addInstance(51L, "Archer B", 3, 0);
        EncounterRun run = activeRun(owner, null, runInstance(200L, testAdversary(50L), 4, 2, 0));
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));

        EncounterRunResponse response = encounterRunService.resetRun(100L, authentication);

        assertThat(response.getId()).isEqualTo(100L);
        assertThat(response.getStartedAt()).isNotNull();
        assertThat(response.getAdversaries()).singleElement().satisfies(instance -> {
            assertThat(instance.getAdversaryId()).isEqualTo(51L);
            assertThat(instance.getLabel()).isEqualTo("Archer B");
            assertThat(instance.getHitPointsMarked()).isZero();
        });
        verify(auditLogger).log(eq(AuditAction.ENCOUNTER_RUN_RESET), any(), anyString());
    }

    @Test
    void resetRun_ByCampaignGameMaster_DoesNotAskWhetherTheyMayViewTheEncounter() {
        authAs(outsiderDetails);
        when(campaignService.hasGameMasterAccess(campaign, authentication)).thenReturn(true);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, campaign)));

        EncounterRunResponse response = encounterRunService.resetRun(100L, authentication);

        assertThat(response.getStartedById()).isEqualTo(1L);
        verifyNoInteractions(encounterService);
    }

    @Test
    void resetRun_CompletedRun_ThrowsAndKeepsItsAdversaries() {
        authAs(ownerDetails);
        EncounterRun run = completedRun(null, runInstance(200L, testAdversary(50L), 4, 2, 0));

        assertThatThrownBy(() -> encounterRunService.resetRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);

        assertThat(run.getEncounterRunAdversaries()).hasSize(1);
    }

    @Test
    void resetRun_EncounterDeleted_Throws() {
        authAs(ownerDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));
        encounter.softDelete();

        assertThatThrownBy(() -> encounterRunService.resetRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void resetRun_CampaignEnded_Throws() {
        authAs(ownerDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, campaign)));
        doThrow(new IllegalStateException("ended")).when(campaignService).validateNotEnded(eq(campaign), anyString());

        assertThatThrownBy(() -> encounterRunService.resetRun(100L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void resetRun_WithoutAccess_Throws() {
        authAs(outsiderDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));

        assertThatThrownBy(() -> encounterRunService.resetRun(100L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    @Test
    void resetRun_LocksTheEncounterBeforeItLoadsTheRun() {
        authAs(ownerDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));

        encounterRunService.resetRun(100L, authentication);

        InOrder order = inOrder(encounterRepository, encounterRunRepository);
        order.verify(encounterRepository).findActiveByIdForUpdate(10L);
        order.verify(encounterRunRepository).findById(100L);
    }

    // ==================== ADD AND REMOVE ADVERSARIES ====================

    private EncounterRun loadable(EncounterRun run) {
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(run));
        return run;
    }

    private Adversary inCatalog(Long id) {
        Adversary adversary = testAdversary(id);
        when(adversaryRepository.findByIdAndDeletedAtIsNull(id)).thenReturn(Optional.of(adversary));
        return adversary;
    }

    private AddEncounterRunAdversaryRequest reinforcements(Long adversaryId, Integer count) {
        return AddEncounterRunAdversaryRequest.builder().adversaryId(adversaryId).count(count).build();
    }

    @Test
    void addRunAdversary_GoesAfterTheAdversariesAlreadyThere() {
        authAs(ownerDetails);
        inCatalog(51L);
        loadable(activeRun(owner, null, runInstance(200L, testAdversary(50L), 4, 2, 3)));

        EncounterRunResponse response = encounterRunService.addRunAdversary(100L,
                AddEncounterRunAdversaryRequest.builder().adversaryId(51L).label("Late").tierOverride(2).build(),
                authentication);

        assertThat(response.getAdversaries()).extracting("adversaryId").containsExactly(50L, 51L);
        assertThat(response.getAdversaries().getFirst().getHitPointsMarked()).isEqualTo(4);
        assertThat(response.getAdversaries().getLast()).satisfies(added -> {
            assertThat(added.getDisplayOrder()).isEqualTo(4);
            assertThat(added.getLabel()).isEqualTo("Late");
            assertThat(added.getTierOverride()).isEqualTo(2);
            assertThat(added.getRetieredStatistics()).isNotNull();
            assertThat(added.getHitPointsMarked()).isZero();
            assertThat(added.getStressMarked()).isZero();
            assertThat(added.getTokens()).isZero();
            assertThat(added.getIsDefeated()).isFalse();
        });
        verify(auditLogger).log(eq(AuditAction.ENCOUNTER_RUN_ADVERSARY_ADDED), any(), anyString());
    }

    @Test
    void addRunAdversary_WithACount_AddsThatManyInTheirOwnPlaces() {
        authAs(ownerDetails);
        inCatalog(51L);
        loadable(activeRun(owner, null));

        EncounterRunResponse response =
                encounterRunService.addRunAdversary(100L, reinforcements(51L, 4), authentication);

        assertThat(response.getAdversaries()).extracting("displayOrder").containsExactly(0, 1, 2, 3);
        assertThat(response.getAdversaries()).extracting("adversaryId").containsOnly(51L);
    }

    @Test
    void addRunAdversary_AdversaryTheCallerMayNotView_AddsNothing() {
        authAs(ownerDetails);
        Adversary hidden = inCatalog(51L);
        EncounterRun run = loadable(activeRun(owner, null));
        doThrow(new EntityNotFoundException("hidden"))
                .when(adversaryService).validateViewPermission(hidden, authentication);

        assertThatThrownBy(() -> encounterRunService.addRunAdversary(100L, reinforcements(51L, null), authentication))
                .isInstanceOf(EntityNotFoundException.class);

        assertThat(run.getEncounterRunAdversaries()).isEmpty();
    }

    @Test
    void addRunAdversary_UnknownOrDeletedAdversary_Throws() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null));

        assertThatThrownBy(() -> encounterRunService.addRunAdversary(100L, reinforcements(99L, null), authentication))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("Adversary not found");
    }

    @Test
    void addAndRemoveRunAdversary_CompletedRun_Throw() {
        authAs(ownerDetails);
        inCatalog(51L);
        EncounterRun run = completedRun(null, runInstance(200L, testAdversary(50L), 0, 0, 0));

        assertThatThrownBy(() -> encounterRunService.addRunAdversary(100L, reinforcements(51L, null), authentication))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> encounterRunService.removeRunAdversary(100L, 200L, authentication))
                .isInstanceOf(IllegalStateException.class);
        assertThat(run.getEncounterRunAdversaries()).hasSize(1);
    }

    @Test
    void addAndRemoveRunAdversary_CampaignEnded_Throw() {
        authAs(ownerDetails);
        inCatalog(51L);
        loadable(activeRun(owner, campaign, runInstance(200L, testAdversary(50L), 0, 0, 0)));
        doThrow(new IllegalStateException("ended")).when(campaignService).validateNotEnded(eq(campaign), anyString());

        assertThatThrownBy(() -> encounterRunService.addRunAdversary(100L, reinforcements(51L, null), authentication))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> encounterRunService.removeRunAdversary(100L, 200L, authentication))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void addAndRemoveRunAdversary_WithoutAccess_Throw() {
        authAs(outsiderDetails);
        inCatalog(51L);
        loadable(activeRun(owner, null, runInstance(200L, testAdversary(50L), 0, 0, 0)));

        assertThatThrownBy(() -> encounterRunService.addRunAdversary(100L, reinforcements(51L, null), authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
        assertThatThrownBy(() -> encounterRunService.removeRunAdversary(100L, 200L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);
    }

    @Test
    void addRunAdversary_LocksTheEncounterBeforeItLoadsTheRun() {
        authAs(ownerDetails);
        inCatalog(51L);
        loadable(activeRun(owner, null));

        encounterRunService.addRunAdversary(100L, reinforcements(51L, null), authentication);

        InOrder order = inOrder(encounterRepository, encounterRunRepository);
        order.verify(encounterRepository).findActiveByIdForUpdate(10L);
        order.verify(encounterRunRepository).findById(100L);
    }

    @Test
    void removeRunAdversary_TakesOutOnlyThatInstance() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null,
                runInstance(200L, testAdversary(50L), 1, 0, 0),
                runInstance(201L, testAdversary(50L), 2, 0, 1),
                runInstance(202L, testAdversary(50L), 3, 0, 2)));

        EncounterRunResponse response = encounterRunService.removeRunAdversary(100L, 201L, authentication);

        assertThat(response.getAdversaries()).extracting("id").containsExactly(200L, 202L);
        assertThat(response.getAdversaries()).extracting("hitPointsMarked").containsExactly(1, 3);
        verify(auditLogger).log(eq(AuditAction.ENCOUNTER_RUN_ADVERSARY_REMOVED), any(), anyString());
    }

    @Test
    void removeRunAdversary_TheLastOne_LeavesAnEmptyRun() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null, runInstance(200L, testAdversary(50L), 0, 0, 0)));

        assertThat(encounterRunService.removeRunAdversary(100L, 200L, authentication).getAdversaries()).isEmpty();
    }

    @Test
    void removeRunAdversary_NotInTheRun_Throws() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null, runInstance(200L, testAdversary(50L), 0, 0, 0)));

        assertThatThrownBy(() -> encounterRunService.removeRunAdversary(100L, 999L, authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void getRun_AdversariesSharingAPlace_AreOrderedById() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null,
                runInstance(202L, testAdversary(50L), 0, 0, 0),
                runInstance(200L, testAdversary(50L), 0, 0, 0),
                runInstance(201L, testAdversary(50L), 0, 0, 0)));

        assertThat(encounterRunService.getRun(100L, authentication).getAdversaries())
                .extracting("id").containsExactly(200L, 201L, 202L);
    }

    // ==================== SPOTLIGHTS ====================

    @Test
    void endGameMasterTurn_LocksTheEncounterThenTheRunsAdversaries() {
        authAs(ownerDetails);
        EncounterRunAdversary instance = runInstance(200L, testAdversary(50L), 0, 0, 0);
        instance.setSpotlightsTaken(3);
        loadable(activeRun(owner, null, instance));
        when(encounterRunAdversaryRepository.findByRunIdForUpdate(100L)).thenReturn(List.of(instance));

        encounterRunService.endGameMasterTurn(100L, authentication);

        assertThat(instance.getSpotlightsTaken()).isZero();
        InOrder order = inOrder(encounterRepository, encounterRunRepository, encounterRunAdversaryRepository);
        order.verify(encounterRepository).findActiveByIdForUpdate(10L);
        order.verify(encounterRunRepository).findById(100L);
        order.verify(encounterRunAdversaryRepository).findByRunIdForUpdate(100L);
    }

    // ==================== CONDITIONS ====================

    @Test
    void addCondition_AlreadyThereUnderAnyCase_IsNotAddedAgain() {
        authAs(ownerDetails);
        EncounterRunAdversary instance = runInstance(200L, testAdversary(50L), 0, 0, 0);
        loadable(activeRun(owner, null, instance));
        when(encounterRunAdversaryRepository.findByIdForUpdate(200L)).thenReturn(Optional.of(instance));
        when(conditionRepository.findByIdAndDeletedAtIsNull(5L))
                .thenReturn(Optional.of(Condition.builder().id(5L).name("Vulnerable").build()));
        when(runConditionRepository.findByEncounterRunAdversaryId(200L)).thenReturn(List.of(
                EncounterRunAdversaryCondition.builder().id(300L).name("vulnerable").build()));

        encounterRunService.addCondition(100L, 200L,
                AddEncounterRunConditionRequest.builder().conditionId(5L).build(), authentication);

        verify(runConditionRepository, never()).save(any());
    }

    @Test
    void getRun_LicensedConditionTheCallerMayNotView_LeavesOutItsName() {
        authAs(ownerDetails);
        EncounterRunAdversary instance = runInstance(200L, testAdversary(50L), 0, 0, 0);
        loadable(activeRun(owner, null, instance));
        when(runConditionRepository.findByRunIds(List.of(100L))).thenReturn(List.of(
                EncounterRunAdversaryCondition.builder().id(300L).encounterRunAdversary(instance)
                        .condition(Condition.builder().id(5L).name("Hexed").isOfficial(true).srd(false).build())
                        .build()));
        when(contentAccessService.mayView(true, false)).thenReturn(false);

        assertThat(encounterRunService.getRun(100L, authentication).getAdversaries().getFirst().getConditions())
                .singleElement().satisfies(condition -> {
                    assertThat(condition.getConditionId()).isEqualTo(5L);
                    assertThat(condition.getName()).isNull();
                });
    }

    // ==================== EXTRA DAMAGE ====================

    @Test
    void startRun_CopiesTheExtraDamageFlag() {
        authAs(ownerDetails);
        encounter.setAdjustmentBonusDamage(true);

        assertThat(encounterRunService.startRun(10L, null, authentication).getAdjustmentBonusDamage()).isTrue();
    }

    @Test
    void getRun_ReadsTheExtraDamageFlagFromTheRun() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null));
        encounter.setAdjustmentBonusDamage(true);

        assertThat(encounterRunService.getRun(100L, authentication).getAdjustmentBonusDamage()).isFalse();
    }

    @Test
    void resetRun_CopiesTheExtraDamageFlagAgain() {
        authAs(ownerDetails);
        loadable(activeRun(owner, null));
        encounter.setAdjustmentBonusDamage(true);

        assertThat(encounterRunService.resetRun(100L, authentication).getAdjustmentBonusDamage()).isTrue();
    }

    // ==================== ENCOUNTER NAME ====================

    @Test
    void getRun_IncludesTheEncounterName() {
        authAs(ownerDetails);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));

        assertThat(encounterRunService.getRun(100L, authentication).getEncounterName()).isEqualTo("Goblin Ambush");
    }

    @Test
    void getRun_LicensedEncounterTheCallerMayNotView_LeavesOutItsName() {
        authAs(ownerDetails);
        encounter.setIsOfficial(true);
        encounter.setSrd(false);
        when(contentAccessService.mayView(true, false)).thenReturn(false);
        when(encounterRunRepository.findById(100L)).thenReturn(Optional.of(activeRun(owner, null)));

        assertThat(encounterRunService.getRun(100L, authentication).getEncounterName()).isNull();
    }

    // ==================== LIST ====================

    @Test
    void listRuns_NoCampaignId_ReturnsCallersOwnRuns() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, null);
        when(encounterRunRepository.findByStartedByIdAndOptionalStatus(1L, null)).thenReturn(List.of(run));

        List<EncounterRunResponse> responses = encounterRunService.listRuns(null, null, authentication);

        assertThat(responses).hasSize(1);
        verify(encounterRunRepository, never()).findByCampaignIdAndOptionalStatus(any(), any());
    }

    @Test
    void listRuns_WithStatusFilter_PassesThroughToRepository() {
        authAs(ownerDetails);
        when(encounterRunRepository.findByStartedByIdAndOptionalStatus(1L, EncounterRunStatus.ACTIVE))
                .thenReturn(List.of());

        encounterRunService.listRuns(EncounterRunStatus.ACTIVE, null, authentication);

        verify(encounterRunRepository).findByStartedByIdAndOptionalStatus(1L, EncounterRunStatus.ACTIVE);
    }

    @Test
    void listRuns_WithCampaignId_RequiresGameMasterAccess() {
        authAs(outsiderDetails);
        doThrow(new InsufficientPermissionsException("nope"))
                .when(campaignService).validateGameMasterAccess(any(), any(), anyString());

        assertThatThrownBy(() -> encounterRunService.listRuns(null, 20L, authentication))
                .isInstanceOf(InsufficientPermissionsException.class);

        verify(encounterRunRepository, never()).findByCampaignIdAndOptionalStatus(any(), any());
    }

    @Test
    void listRuns_WithCampaignId_ReturnsThatCampaignsRuns() {
        authAs(ownerDetails);
        EncounterRun run = activeRun(owner, campaign);
        when(encounterRunRepository.findByCampaignIdAndOptionalStatus(20L, null)).thenReturn(List.of(run));

        List<EncounterRunResponse> responses = encounterRunService.listRuns(null, 20L, authentication);

        assertThat(responses).hasSize(1);
        verify(encounterRunRepository, never()).findByStartedByIdAndOptionalStatus(any(), any());
    }

    @Test
    void listRuns_UnknownCampaign_Throws() {
        when(campaignRepository.findActiveById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> encounterRunService.listRuns(null, 999L, authentication))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void listRuns_DoesNotExpandAdversaryStatBlocks() {
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findByStartedByIdAndOptionalStatus(1L, null)).thenReturn(List.of(run));

        List<EncounterRunResponse> responses = encounterRunService.listRuns(null, null, authentication);

        assertThat(responses.get(0).getAdversaries().get(0).getAdversary()).isNull();
    }

    @Test
    void listRuns_DoesNotBatchLoadFeaturesOrExperiences() {
        // The list endpoint must stay lightweight -- no per-adversary batch query at all, not
        // even an empty-result one.
        authAs(ownerDetails);
        Adversary adversary = testAdversary(50L);
        EncounterRun run = activeRun(owner, null, runInstance(200L, adversary, 0, 0, 0));
        when(encounterRunRepository.findByStartedByIdAndOptionalStatus(1L, null)).thenReturn(List.of(run));

        encounterRunService.listRuns(null, null, authentication);

        verify(adversaryRepository, never()).findAllByIdInWithFeatures(any());
        verify(adversaryRepository, never()).findAllByIdInWithExperiences(any());
    }
}
