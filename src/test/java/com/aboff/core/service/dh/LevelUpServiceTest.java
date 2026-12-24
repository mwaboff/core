package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.AdvancementChoice;
import com.aboff.core.model.dto.dh.request.DomainCardTradeRequest;
import com.aboff.core.model.dto.dh.request.LevelUpRequest;
import com.aboff.core.model.dto.dh.response.CharacterSheetResponse;
import com.aboff.core.model.dto.dh.response.AvailableAdvancement;
import com.aboff.core.model.dto.dh.response.DomainAccessResponse;
import com.aboff.core.model.dto.dh.response.LevelUpOptionsResponse;
import com.aboff.core.model.dto.dh.response.LevelUpResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.*;
import com.aboff.core.model.entity.dh.Class;
import com.aboff.core.model.enums.AdvancementType;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.model.enums.SubclassLevel;
import com.aboff.core.model.enums.Trait;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.*;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for LevelUpService.
 * Tests level-up options, advancement application, validation, and undo operations.
 */
@ExtendWith(MockitoExtension.class)
class LevelUpServiceTest {

    @Mock
    private CharacterSheetRepository characterSheetRepository;
    @Mock
    private CharacterSheetDomainCardRepository characterSheetDomainCardRepository;
    @Mock
    private CharacterAdvancementLogRepository characterAdvancementLogRepository;
    @Mock
    private ExperienceRepository experienceRepository;
    @Mock
    private DomainCardRepository domainCardRepository;
    @Mock
    private SubclassCardRepository subclassCardRepository;
    @Mock
    private SubclassPathRepository subclassPathRepository;
    @Mock
    private CompanionRepository companionRepository;
    @Mock
    private CompanionService companionService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleHierarchyService roleHierarchyService;
    @Mock
    private CharacterSheetService characterSheetService;
    @Mock
    private CharacterSheetCardStateService cardStateService;
    @Mock
    private AuditLogger auditLogger;
    @Mock
    private Authentication authentication;

    private ObjectMapper objectMapper = new ObjectMapper();
    private LevelUpService levelUpService;

    private User testOwner;
    private CustomUserDetails testUserDetails;

    @BeforeEach
    void setUp() {
        levelUpService = new LevelUpService(
                characterSheetRepository, characterSheetDomainCardRepository,
                characterAdvancementLogRepository, experienceRepository,
                domainCardRepository, subclassCardRepository, subclassPathRepository,
                companionRepository, companionService,
                userRepository, roleHierarchyService, characterSheetService, cardStateService, auditLogger, objectMapper
        );

        testOwner = User.builder().id(1L).username("player1").email("player1@test.com").role(Role.USER).build();
        testUserDetails = new CustomUserDetails(testOwner);
        lenient().when(authentication.getPrincipal()).thenReturn(testUserDetails);
    }

    // ==================== TIER CALCULATION TESTS ====================

    @Test
    void getTierForLevel_ReturnsCorrectTierForAllLevels() {
        assertThat(levelUpService.getTierForLevel(1)).isEqualTo(1);
        assertThat(levelUpService.getTierForLevel(2)).isEqualTo(2);
        assertThat(levelUpService.getTierForLevel(3)).isEqualTo(2);
        assertThat(levelUpService.getTierForLevel(4)).isEqualTo(2);
        assertThat(levelUpService.getTierForLevel(5)).isEqualTo(3);
        assertThat(levelUpService.getTierForLevel(6)).isEqualTo(3);
        assertThat(levelUpService.getTierForLevel(7)).isEqualTo(3);
        assertThat(levelUpService.getTierForLevel(8)).isEqualTo(4);
        assertThat(levelUpService.getTierForLevel(9)).isEqualTo(4);
        assertThat(levelUpService.getTierForLevel(10)).isEqualTo(4);
    }

    // ==================== GET LEVEL-UP OPTIONS TESTS ====================

    @Test
    void getLevelUpOptions_Level1Character_ReturnsCorrectStructure() {
        CharacterSheet sheet = buildSheet(1);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getCurrentLevel()).isEqualTo(1);
        assertThat(response.getNextLevel()).isEqualTo(2);
        assertThat(response.getCurrentTier()).isEqualTo(1);
        assertThat(response.getNextTier()).isEqualTo(2);
        assertThat(response.isTierTransition()).isTrue();
        assertThat(response.getAvailableAdvancements()).isNotEmpty();
        assertThat(response.getMaxEquippedDomainCards()).isEqualTo(5);
    }

    @Test
    void getLevelUpOptions_WithSomeAdvancementsUsed_ReturnsCorrectRemainingCounts() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));

        // Create a log entry with one BOOST_TRAITS usage
        String advData = objectMapper.writeValueAsString(Map.of(
                "advancements", List.of(
                        Map.of("type", "BOOST_TRAITS", "traits", List.of("AGILITY", "STRENGTH")),
                        Map.of("type", "GAIN_HP")
                )
        ));
        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advData).build();

        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of(log));
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        // BOOST_TRAITS should have 2 remaining (3 limit - 1 used)
        var boostTraits = response.getAvailableAdvancements().stream()
                .filter(a -> a.getType() == AdvancementType.BOOST_TRAITS).findFirst().orElseThrow();
        assertThat(boostTraits.getRemaining()).isEqualTo(2);

        // GAIN_HP should have 1 remaining (2 limit - 1 used)
        var gainHp = response.getAvailableAdvancements().stream()
                .filter(a -> a.getType() == AdvancementType.GAIN_HP).findFirst().orElseThrow();
        assertThat(gainHp.getRemaining()).isEqualTo(1);
    }

    @Test
    void getLevelUpOptions_SubclassUpgradeInTierThree_LeavesNoMulticlassUntilTierFour() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(5));
        stubLogs(sheet, pastLevelUp(5, Map.of("type", "UPGRADE_SUBCLASS", "subclassCardId", 10), Map.of("type", "GAIN_HP")));

        AvailableAdvancement multiclass = optionOf(AdvancementType.MULTICLASS);
        assertThat(multiclass.getRemaining()).isZero();
        assertThat(multiclass.getUnavailableReason()).isEqualTo("Upgrading your subclass used this option");
        assertThat(multiclass.getMutuallyExclusiveWith()).containsExactly(AdvancementType.UPGRADE_SUBCLASS);

        sheet.setLevel(7);
        assertThat(optionOf(AdvancementType.MULTICLASS).getRemaining()).isEqualTo(1);
    }

    @Test
    void getLevelUpOptions_ThrowsForMaxLevelCharacter() {
        CharacterSheet sheet = buildSheet(10);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));

        assertThatThrownBy(() -> levelUpService.getLevelUpOptions(1L, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("maximum level");
    }

    // ==================== LEVEL UP - HAPPY PATH TESTS ====================

    @Test
    void levelUp_NonTierBoundary_AppliesAdvancementsAndIncrementsThresholds() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        assertThat(sheet.getLevel()).isEqualTo(3);
        assertThat(sheet.getHitPointMax()).isEqualTo(7); // was 6 + 1
        assertThat(sheet.getStressMax()).isEqualTo(7); // was 6 + 1
        assertThat(sheet.getMajorDamageThreshold()).isEqualTo(4); // was 3 + 1
        assertThat(sheet.getSevereDamageThreshold()).isEqualTo(7); // was 6 + 1
    }

    @Test
    void levelUp_TierBoundary_CreatesExperienceAndIncrementsProficiency() {
        CharacterSheet sheet = buildSheet(1);
        sheet.setProficiency(0);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        Experience savedExp = Experience.builder().id(42L).description("Battle hardened").modifier(2).build();
        when(experienceRepository.save(any())).thenReturn(savedExp);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Battle hardened")
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        assertThat(sheet.getProficiency()).isEqualTo(1);
        verify(experienceRepository).save(any(Experience.class));
    }

    @Test
    void levelUp_TierBoundaryEnteringTier3_ClearsTraitMarks() {
        CharacterSheet sheet = buildSheet(4);
        sheet.setAgilityMarked(true);
        sheet.setStrengthMarked(true);
        sheet.setProficiency(1);
        sheet.setMajorDamageThreshold(6);
        sheet.setSevereDamageThreshold(10);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenReturn(Experience.builder().id(50L).description("test").modifier(2).build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Tier 3 experience")
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getAgilityMarked()).isFalse();
        assertThat(sheet.getStrengthMarked()).isFalse();
    }

    @Test
    void levelUp_TierBoundaryEnteringTier4_ClearsTraitMarks() {
        CharacterSheet sheet = buildSheet(7);
        sheet.setFinesseMarked(true);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(9);
        sheet.setSevereDamageThreshold(14);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenReturn(Experience.builder().id(51L).description("test").modifier(2).build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Tier 4 experience")
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getFinesseMarked()).isFalse();
    }

    // ==================== EACH ADVANCEMENT TYPE TESTS ====================

    @Test
    void levelUp_BoostTraits_IncrementsModifiersAndMarks() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setAgilityModifier(1);
        sheet.setStrengthModifier(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getAgilityModifier()).isEqualTo(2);
        assertThat(sheet.getStrengthModifier()).isEqualTo(3);
        assertThat(sheet.getAgilityMarked()).isTrue();
        assertThat(sheet.getStrengthMarked()).isTrue();
    }

    @Test
    void levelUp_GainHp_IncrementsHitPointMax() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setHitPointMax(6);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getHitPointMax()).isEqualTo(8);
    }

    @Test
    void levelUp_GainStress_IncrementsStressMax() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setStressMax(6);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getStressMax()).isEqualTo(7);
    }

    @Test
    void levelUp_BoostExperiences_IncrementsExperienceModifiers() {
        CharacterSheet sheet = buildSheet(3);
        Experience exp1 = Experience.builder().id(10L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp1").build();
        Experience exp2 = Experience.builder().id(11L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp2").build();
        sheet.setExperiences(new HashSet<>(Set.of(exp1, exp2)));
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L, 11L))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(exp1.getModifier()).isEqualTo(3);
        assertThat(exp2.getModifier()).isEqualTo(3);
    }

    @Test
    void levelUp_GainDomainCard_AddsDomainCardWithEquippedFlag() {
        CharacterSheet sheet = buildSheetWithSubclassCards(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        DomainCard card = buildDomainCard(20L, 2);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(domainCardRepository.findById(20L)).thenReturn(Optional.of(card));
        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.GAIN_DOMAIN_CARD)
                                .domainCardId(20L)
                                .equipDomainCard(true)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        ArgumentCaptor<CharacterSheetDomainCard> captor = ArgumentCaptor.forClass(CharacterSheetDomainCard.class);
        verify(characterSheetDomainCardRepository, atLeastOnce()).save(captor.capture());
        var saved = captor.getAllValues().stream()
                .filter(c -> c.getDomainCard().getId().equals(20L))
                .findFirst().orElseThrow();
        assertThat(saved.getEquipped()).isTrue();
    }

    @Test
    void levelUp_BoostEvasion_IncrementsEvasion() {
        CharacterSheet sheet = buildSheet(3);
        sheet.setEvasion(10);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.BOOST_EVASION).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getEvasion()).isEqualTo(11);
    }

    @Test
    void levelUp_UpgradeSubclass_AddsSubclassCard() {
        CharacterSheet sheet = buildSheetWithSubclassCards(5);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        SubclassCard specCard = buildSubclassCard(30L, SubclassLevel.SPECIALIZATION, sheet.getSubclassCards().iterator().next().getSubclassPath());
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(subclassCardRepository.findById(30L)).thenReturn(Optional.of(specCard));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.UPGRADE_SUBCLASS)
                                .subclassCardId(30L)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getSubclassCards()).contains(specCard);
    }

    @Test
    void levelUp_BoostProficiency_IncrementsProficiency() {
        CharacterSheet sheet = buildSheet(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.BOOST_PROFICIENCY).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getProficiency()).isEqualTo(3);
    }

    @Test
    void levelUp_UpgradeComboDie_FromNullStepsToD6() {
        CharacterSheet sheet = buildBrawlerSheet(6);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getComboDie()).isEqualTo(com.aboff.core.model.enums.DiceType.D6);
    }

    @Test
    void levelUp_UpgradeComboDie_StepsFromExistingDieBySingleSize() {
        CharacterSheet sheet = buildBrawlerSheet(6);
        sheet.setComboDie(com.aboff.core.model.enums.DiceType.D8);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getComboDie()).isEqualTo(com.aboff.core.model.enums.DiceType.D10);
    }

    @Test
    void levelUp_UpgradeComboDie_RejectedTwiceInSameTier() throws Exception {
        CharacterSheet sheet = buildBrawlerSheet(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));

        String advData = objectMapper.writeValueAsString(Map.of(
                "advancements", List.of(Map.of("type", "UPGRADE_COMBO_DIE"), Map.of("type", "GAIN_HP"))
        ));
        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advData).build();
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of(log));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_UpgradeComboDie_AllowedAgainInNextTier() {
        // A prior UPGRADE_COMBO_DIE usage in tier 2 must not count against tier 3.
        CharacterSheet sheet = buildBrawlerSheet(6);
        sheet.setComboDie(com.aboff.core.model.enums.DiceType.D6);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        stubLogs(sheet, pastLevelUp(3, Map.of("type", "UPGRADE_COMBO_DIE"), Map.of("type", "GAIN_HP")));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getComboDie()).isEqualTo(com.aboff.core.model.enums.DiceType.D8);
    }

    @Test
    void levelUp_UpgradeComboDie_RejectedWhenAlreadyAtMaximum() {
        CharacterSheet sheet = buildBrawlerSheet(6);
        sheet.setComboDie(com.aboff.core.model.enums.DiceType.D20);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("maximum");
    }

    @Test
    void getLevelUpOptions_OmitsUpgradeComboDieWithoutComboStrikeFeature() {
        CharacterSheet sheet = buildSheetWithSubclassCards(5);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getAvailableAdvancements())
                .noneMatch(a -> a.getType() == AdvancementType.UPGRADE_COMBO_DIE);
    }

    @Test
    void getLevelUpOptions_OmitsUpgradeComboDieWhenCharacterHasNoClass() {
        CharacterSheet sheet = buildSheet(5);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getAvailableAdvancements())
                .noneMatch(a -> a.getType() == AdvancementType.UPGRADE_COMBO_DIE);
    }

    @Test
    void getLevelUpOptions_IncludesUpgradeComboDieWithComboStrikeFeature() {
        CharacterSheet sheet = buildBrawlerSheet(5);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getAvailableAdvancements())
                .anyMatch(a -> a.getType() == AdvancementType.UPGRADE_COMBO_DIE);
    }

    @Test
    void getLevelUpOptions_IncludesUpgradeComboDieWhenFeatureNameHasMixedCaseAndPadding() {
        CharacterSheet sheet = buildBrawlerSheet(5, "  combo strike  ");
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getAvailableAdvancements())
                .anyMatch(a -> a.getType() == AdvancementType.UPGRADE_COMBO_DIE);
    }

    @Test
    void levelUp_UpgradeComboDie_RejectedWithoutComboStrikeFeature() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Combo Strike");
    }

    @Test
    void levelUp_UpgradeComboDie_AllowedWhenFeatureNameHasMixedCaseAndPadding() {
        CharacterSheet sheet = buildBrawlerSheet(6, "  combo strike  ");
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.UPGRADE_COMBO_DIE).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getComboDie()).isEqualTo(com.aboff.core.model.enums.DiceType.D6);
    }

    @Test
    void undoLevelUp_ReversesUpgradeComboDieFromNull() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setComboDie(com.aboff.core.model.enums.DiceType.D6);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = new LinkedHashMap<>();
        // Map.of() rejects null values, so the "no previous die" case (null previousComboDie) is
        // built manually via a mutable LinkedHashMap.
        List<Map<String, Object>> advancements = new ArrayList<>();
        Map<String, Object> comboAdv = new LinkedHashMap<>();
        comboAdv.put("type", "UPGRADE_COMBO_DIE");
        comboAdv.put("previousComboDie", null);
        advancements.add(comboAdv);
        advancements.add(Map.of("type", "GAIN_HP"));
        advDataMap.put("advancements", advancements);
        advDataMap.put("previousDamageThresholds", Map.of("major", 3, "severe", 6));
        advDataMap.put("previousValues", Map.of(
                "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
        ));

        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getComboDie()).isNull();
    }

    @Test
    void undoLevelUp_ReversesUpgradeComboDieToPreviousSize() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setComboDie(com.aboff.core.model.enums.DiceType.D10);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = new LinkedHashMap<>();
        List<Map<String, Object>> advancements = new ArrayList<>();
        Map<String, Object> comboAdv = new LinkedHashMap<>();
        comboAdv.put("type", "UPGRADE_COMBO_DIE");
        comboAdv.put("previousComboDie", "D8");
        advancements.add(comboAdv);
        advancements.add(Map.of("type", "GAIN_HP"));
        advDataMap.put("advancements", advancements);
        advDataMap.put("previousDamageThresholds", Map.of("major", 3, "severe", 6));
        advDataMap.put("previousValues", Map.of(
                "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
        ));

        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getComboDie()).isEqualTo(com.aboff.core.model.enums.DiceType.D8);
    }

    @Test
    void levelUp_Multiclass_AddsFoundationCard() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);

        // Build a foundation card from a different class
        Class newClass = Class.builder().id(99L).name("Ranger").build();
        SubclassPath newPath = SubclassPath.builder().id(99L).name("Hunter").associatedClass(newClass)
                .associatedDomains(Set.of(Domain.builder().id(2L).name("Sage").build())).build();
        SubclassCard foundationCard = SubclassCard.builder().id(40L).name("Hunter Foundation")
                .level(SubclassLevel.FOUNDATION).subclassPath(newPath).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(subclassCardRepository.findById(40L)).thenReturn(Optional.of(foundationCard));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.MULTICLASS)
                                .subclassCardId(40L)
                                .multiclassDomainId(2L)
                                .build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getSubclassCards()).contains(foundationCard);
    }

    // ==================== DOMAIN CARD TESTS ====================

    @Test
    void levelUp_AddsNewDomainCardFromStep4() {
        CharacterSheet sheet = buildSheetWithSubclassCards(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        DomainCard newCard = buildDomainCard(25L, 2);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(domainCardRepository.findById(25L)).thenReturn(Optional.of(newCard));
        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newDomainCardId(25L)
                .equipNewDomainCard(true)
                .build();

        levelUpService.levelUp(1L, request, authentication);

        verify(characterSheetDomainCardRepository, atLeastOnce()).save(any(CharacterSheetDomainCard.class));
    }

    @Test
    void levelUp_ProcessesTrades() {
        CharacterSheet sheet = buildSheetWithSubclassCards(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        DomainCard outCard = buildDomainCard(30L, 2);
        DomainCard inCard = buildDomainCard(31L, 2);
        CharacterSheetDomainCard outCsdc = CharacterSheetDomainCard.builder()
                .id(100L).characterSheet(sheet).domainCard(outCard).equipped(true).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(1L, 30L))
                .thenReturn(Optional.of(outCsdc));
        when(domainCardRepository.findById(31L)).thenReturn(Optional.of(inCard));
        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .trades(List.of(DomainCardTradeRequest.builder()
                        .tradeOutCardIds(List.of(30L))
                        .tradeInCardIds(List.of(31L))
                        .build()))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        verify(characterSheetDomainCardRepository).delete(outCsdc);
    }

    // ==================== VALIDATION ERROR TESTS ====================

    @Test
    void levelUp_ThrowsWhenAtMaxLevel() {
        CharacterSheet sheet = buildSheet(10);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("maximum level");
    }

    @Test
    void levelUp_ThrowsWhenAdvancementTypeNotAvailableInTier() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.BOOST_PROFICIENCY).build() // requires tier 3
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not available in tier");
    }

    @Test
    void levelUp_ThrowsWhenAdvancementUsageExhaustedInTier() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));

        // Create logs that exhaust GAIN_HP usage (limit 2)
        String advData1 = objectMapper.writeValueAsString(Map.of(
                "advancements", List.of(Map.of("type", "GAIN_HP"), Map.of("type", "GAIN_HP"))
        ));
        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advData1).build();
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of(log));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_ThrowsWhenSameTypeUsedTwiceButOnly1Remaining() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));

        String advData = objectMapper.writeValueAsString(Map.of(
                "advancements", List.of(Map.of("type", "GAIN_STRESS"), Map.of("type", "GAIN_HP"))
        ));
        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advData).build();
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of(log));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build() // 1 used + 2 requested = 3 > limit 2
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_ThrowsForBoostTraitsWithWrongNumberOfTraits() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY)) // only 1 trait
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactly 2 traits");
    }

    @Test
    void levelUp_ThrowsForBoostTraitsWithAlreadyMarkedTrait() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setAgilityMarked(true);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already marked");
    }

    @Test
    void levelUp_AllowsMarkedTraitsForBoostTraitsDuringTier3Transition() {
        CharacterSheet sheet = buildSheet(4);
        sheet.setAgilityMarked(true);
        sheet.setStrengthMarked(true);
        sheet.setProficiency(1);
        sheet.setMajorDamageThreshold(6);
        sheet.setSevereDamageThreshold(10);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenReturn(Experience.builder().id(50L).description("test").modifier(2).build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .newExperienceDescription("Tier 3 experience")
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        // Traits should be re-marked after being cleared and boosted
        assertThat(sheet.getAgilityMarked()).isTrue();
        assertThat(sheet.getStrengthMarked()).isTrue();
        // Modifiers should have been incremented
        assertThat(sheet.getAgilityModifier()).isEqualTo(1);
        assertThat(sheet.getStrengthModifier()).isEqualTo(1);
    }

    @Test
    void levelUp_AllowsMarkedTraitsForBoostTraitsDuringTier4Transition() {
        CharacterSheet sheet = buildSheet(7);
        sheet.setFinesseMarked(true);
        sheet.setInstinctMarked(true);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(9);
        sheet.setSevereDamageThreshold(14);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenReturn(Experience.builder().id(51L).description("test").modifier(2).build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.FINESSE, Trait.INSTINCT))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Tier 4 experience")
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        assertThat(sheet.getFinesseMarked()).isTrue();
        assertThat(sheet.getInstinctMarked()).isTrue();
        assertThat(sheet.getFinesseModifier()).isEqualTo(1);
        assertThat(sheet.getInstinctModifier()).isEqualTo(1);
    }

    @Test
    void levelUp_StillRejectsMarkedTraitsAtLevel2TierTransition() {
        CharacterSheet sheet = buildSheet(1);
        sheet.setAgilityMarked(true);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .newExperienceDescription("Tier 2 experience")
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already marked");
    }

    @Test
    void levelUp_ThrowsWhenUpgradeSubclassAndMulticlassBothChosen() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.UPGRADE_SUBCLASS)
                                .subclassCardId(30L)
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.MULTICLASS)
                                .subclassCardId(40L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Exactly 2 advancement slots");
    }

    @Test
    void levelUp_ThrowsWhenTierTransitionMissingNewExperienceDescription() {
        CharacterSheet sheet = buildSheet(1);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("experience description is required");
    }

    @Test
    void levelUp_ThrowsWhenEquippedCountWouldExceed5() {
        CharacterSheet sheet = buildSheetWithSubclassCards(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        DomainCard newCard = buildDomainCard(25L, 2);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(6L);
        when(domainCardRepository.findById(25L)).thenReturn(Optional.of(newCard));

        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newDomainCardId(25L)
                .equipNewDomainCard(true)
                // no unequipDomainCardId
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds maximum");
    }

    // ==================== UNDO LEVEL-UP TESTS ====================

    @Test
    void undoLevelUp_ReversesNonTierBoundaryLevelUp() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setHitPointMax(7);
        sheet.setStressMax(7);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "GAIN_HP"),
                        Map.of("type", "GAIN_STRESS")
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        CharacterSheetResponse response = levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getLevel()).isEqualTo(2);
        assertThat(sheet.getHitPointMax()).isEqualTo(6);
        assertThat(sheet.getStressMax()).isEqualTo(6);
        assertThat(sheet.getMajorDamageThreshold()).isEqualTo(3);
        assertThat(sheet.getSevereDamageThreshold()).isEqualTo(6);
        verify(characterAdvancementLogRepository).deleteAll(List.of(log));
    }

    @Test
    void undoLevelUp_ClampsHitPointMarkedWhenExceedsNewMax() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setHitPointMax(7);
        sheet.setHitPointMarked(7);
        sheet.setStressMax(7);
        sheet.setStressMarked(0);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "GAIN_HP"),
                        Map.of("type", "GAIN_STRESS")
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getHitPointMax()).isEqualTo(6);
        assertThat(sheet.getHitPointMarked()).isEqualTo(6);
        assertThat(sheet.getStressMax()).isEqualTo(6);
        assertThat(sheet.getStressMarked()).isEqualTo(0);
    }

    @Test
    void undoLevelUp_ClampsStressMarkedWhenExceedsNewMax() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        sheet.setHitPointMax(7);
        sheet.setHitPointMarked(0);
        sheet.setStressMax(7);
        sheet.setStressMarked(7);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "GAIN_HP"),
                        Map.of("type", "GAIN_STRESS")
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getHitPointMax()).isEqualTo(6);
        assertThat(sheet.getHitPointMarked()).isEqualTo(0);
        assertThat(sheet.getStressMax()).isEqualTo(6);
        assertThat(sheet.getStressMarked()).isEqualTo(6);
    }

    @Test
    void undoLevelUp_ReversesTierBoundaryLevelUp() throws Exception {
        CharacterSheet sheet = buildSheet(2);
        sheet.setProficiency(1);
        Experience newExp = Experience.builder().id(42L).description("Battle hardened").modifier(2).characterSheet(sheet).createdBy(testOwner).build();
        sheet.setExperiences(new HashSet<>(Set.of(newExp)));
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "GAIN_HP"),
                        Map.of("type", "GAIN_STRESS")
                ),
                "tierAchievements", Map.of(
                        "experienceCreatedId", 42,
                        "proficiencyIncremented", true
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(1).toLevel(2).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(1).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getLevel()).isEqualTo(1);
        assertThat(sheet.getProficiency()).isEqualTo(0);
        verify(experienceRepository).deleteById(42L);
    }

    @Test
    void undoLevelUp_ThrowsWhenNoAdvancementHistory() {
        CharacterSheet sheet = buildSheet(1);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of());

        assertThatThrownBy(() -> levelUpService.undoLevelUp(1L, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No level-up history found");
    }

    @Test
    void undoLevelUp_ThrowsWhenNoLogReachesTheCurrentLevel() {
        stubSheet(buildSheet(5));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, 5)).thenReturn(List.of());

        assertThatThrownBy(() -> levelUpService.undoLevelUp(1L, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No level-up history found for level 5");
    }

    @Test
    void undoLevelUp_WithGainDomainCardAdvancement_RemovesDomainCardFromCollection() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        DomainCard domainCard = buildDomainCard(5L, 2);
        CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                .id(100L).characterSheet(sheet).domainCard(domainCard).equipped(true).build();
        sheet.getCharacterSheetDomainCards().add(csdc);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "GAIN_DOMAIN_CARD", "domainCardId", 5)
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getCharacterSheetDomainCards()).isEmpty();
        assertThat(sheet.getLevel()).isEqualTo(2);
    }

    @Test
    void undoLevelUp_WithNewDomainCard_RemovesDomainCardFromCollection() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        DomainCard domainCard = buildDomainCard(7L, 2);
        CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                .id(101L).characterSheet(sheet).domainCard(domainCard).equipped(true).build();
        sheet.getCharacterSheetDomainCards().add(csdc);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(Map.of("type", "GAIN_HP")),
                "newDomainCard", Map.of("domainCardId", 7),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getCharacterSheetDomainCards()).isEmpty();
    }

    @Test
    void undoLevelUp_WithTrades_RemovesTradedInAndReAddsTradedOut() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        DomainCard tradedInCard = buildDomainCard(10L, 2);
        CharacterSheetDomainCard tradedInCsdc = CharacterSheetDomainCard.builder()
                .id(102L).characterSheet(sheet).domainCard(tradedInCard).equipped(true).build();
        sheet.getCharacterSheetDomainCards().add(tradedInCsdc);

        DomainCard tradedOutCard = buildDomainCard(20L, 1);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(Map.of("type", "GAIN_HP")),
                "trades", List.of(Map.of(
                        "inIds", List.of(10),
                        "outIds", List.of(20),
                        "outEquipped", List.of(20)
                )),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(domainCardRepository.findById(20L)).thenReturn(Optional.of(tradedOutCard));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getCharacterSheetDomainCards()).hasSize(1);
        CharacterSheetDomainCard restoredCard = sheet.getCharacterSheetDomainCards().iterator().next();
        assertThat(restoredCard.getDomainCard().getId()).isEqualTo(20L);
        assertThat(restoredCard.getEquipped()).isTrue();
    }

    @Test
    void undoLevelUp_WithUnequipDomainCard_ReEquipsCard() throws Exception {
        CharacterSheet sheet = buildSheet(3);
        DomainCard domainCard = buildDomainCard(15L, 1);
        CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                .id(103L).characterSheet(sheet).domainCard(domainCard).equipped(false).build();
        sheet.getCharacterSheetDomainCards().add(csdc);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(Map.of("type", "GAIN_HP")),
                "unequipDomainCardId", 15,
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(), "experienceModifiers", Map.of()
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(2).toLevel(3).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(2).build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getCharacterSheetDomainCards()).hasSize(1);
        assertThat(sheet.getCharacterSheetDomainCards().iterator().next().getEquipped()).isTrue();
    }

    // ==================== BOOST NEW EXPERIENCE TESTS ====================

    @Test
    void levelUp_BoostExperiencesWithNewTierExperience_BothExperiencesGetBoosted() {
        // Tier transition (level 1 -> 2) with BOOST_EXPERIENCES + boostNewExperience=true
        CharacterSheet sheet = buildSheet(1);
        Experience existingExp = Experience.builder().id(10L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("existing exp").build();
        sheet.setExperiences(new HashSet<>(Set.of(existingExp)));
        sheet.setProficiency(0);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        Experience savedNewExp = Experience.builder().id(42L).description("Battle hardened").modifier(2).characterSheet(sheet).createdBy(testOwner).build();
        when(experienceRepository.save(any())).thenAnswer(i -> {
            Experience e = i.getArgument(0);
            if (e.getId() == null) {
                // New experience being created by tier achievements
                savedNewExp.setCharacterSheet(sheet);
                sheet.getExperiences().add(savedNewExp);
                return savedNewExp;
            }
            return e;
        });

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L))
                                .boostNewExperience(true)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .newExperienceDescription("Battle hardened")
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        // Existing experience boosted from 2 to 3
        assertThat(existingExp.getModifier()).isEqualTo(3);
        // New tier experience boosted from 2 to 3
        assertThat(savedNewExp.getModifier()).isEqualTo(3);
    }

    @Test
    void levelUp_BoostNewExperience_RequiresTierTransition() {
        // Non-tier-transition (level 2 -> 3) with boostNewExperience=true should throw
        CharacterSheet sheet = buildSheet(2);
        Experience exp = Experience.builder().id(10L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp").build();
        sheet.setExperiences(new HashSet<>(Set.of(exp)));
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L))
                                .boostNewExperience(true)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("boostNewExperience is only valid during tier transitions");
    }

    @Test
    void levelUp_BoostNewExperience_RequiresExactlyOneExperienceId() {
        // Tier transition with boostNewExperience=true but 2 experience IDs should throw
        CharacterSheet sheet = buildSheet(1);
        Experience exp1 = Experience.builder().id(10L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp1").build();
        Experience exp2 = Experience.builder().id(11L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp2").build();
        sheet.setExperiences(new HashSet<>(Set.of(exp1, exp2)));
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L, 11L))
                                .boostNewExperience(true)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .newExperienceDescription("New tier experience")
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("boostNewExperience requires exactly 1 experience ID");
    }

    @Test
    void levelUp_BoostNewExperienceDefaultFalse_ExistingBehaviorPreserved() {
        // Default boostNewExperience=false should still require 2 experience IDs
        CharacterSheet sheet = buildSheet(3);
        Experience exp1 = Experience.builder().id(10L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp1").build();
        Experience exp2 = Experience.builder().id(11L).modifier(2).characterSheet(sheet).createdBy(testOwner).description("exp2").build();
        sheet.setExperiences(new HashSet<>(Set.of(exp1, exp2)));
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(experienceRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L, 11L))
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        LevelUpResponse response = levelUpService.levelUp(1L, request, authentication);

        assertThat(response).isNotNull();
        assertThat(exp1.getModifier()).isEqualTo(3);
        assertThat(exp2.getModifier()).isEqualTo(3);
    }

    @Test
    void undoLevelUp_WithBoostedNewExperience_ReversesCorrectly() throws Exception {
        // Undo a tier transition that used boostNewExperience
        // The new experience should be deleted by reverseTierAchievements
        // The existing experience should be restored to its previous modifier
        CharacterSheet sheet = buildSheet(2);
        sheet.setProficiency(1);
        Experience existingExp = Experience.builder().id(10L).modifier(3).characterSheet(sheet).createdBy(testOwner).description("existing").build();
        Experience newExp = Experience.builder().id(42L).modifier(3).characterSheet(sheet).createdBy(testOwner).description("new tier exp").build();
        sheet.setExperiences(new HashSet<>(Set.of(existingExp, newExp)));
        sheet.setHitPointMax(7);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);

        Map<String, Object> advDataMap = Map.of(
                "advancements", List.of(
                        Map.of("type", "BOOST_EXPERIENCES", "experienceIds", List.of(10, 42), "boostNewExperience", true),
                        Map.of("type", "GAIN_HP")
                ),
                "tierAchievements", Map.of(
                        "experienceCreatedId", 42,
                        "proficiencyIncremented", true
                ),
                "previousDamageThresholds", Map.of("major", 3, "severe", 6),
                "previousValues", Map.of(
                        "proficiency", 0, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                        "traitModifiers", Map.of(), "traitMarks", Map.of(),
                        "experienceModifiers", Map.of("10", 2)
                )
        );
        String advJson = objectMapper.writeValueAsString(advDataMap);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(1).toLevel(2).tier(2).advancementData(advJson).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().level(1).build());
        when(experienceRepository.findById(10L)).thenReturn(Optional.of(existingExp));

        levelUpService.undoLevelUp(1L, authentication);

        // Existing experience should be restored to modifier 2
        assertThat(existingExp.getModifier()).isEqualTo(2);
        // New experience should be deleted
        verify(experienceRepository).deleteById(42L);
        // Level should be back to 1
        assertThat(sheet.getLevel()).isEqualTo(1);
        // Proficiency should be decremented
        assertThat(sheet.getProficiency()).isEqualTo(0);
    }

    // ==================== DUPLICATE ADVANCEMENT SELECTION TESTS ====================

    @Test
    void levelUp_duplicateGainHp_succeeds() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setHitPointMax(6);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getHitPointMax()).isEqualTo(8);
    }

    @Test
    void levelUp_duplicateGainStress_succeeds() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setStressMax(6);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getStressMax()).isEqualTo(8);
    }

    @Test
    void levelUp_duplicateBoostTraits_withDistinctTraits_succeeds() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setAgilityModifier(0);
        sheet.setStrengthModifier(0);
        sheet.setFinesseModifier(0);
        sheet.setInstinctModifier(0);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.FINESSE, Trait.INSTINCT))
                                .build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        assertThat(sheet.getAgilityModifier()).isEqualTo(1);
        assertThat(sheet.getStrengthModifier()).isEqualTo(1);
        assertThat(sheet.getFinesseModifier()).isEqualTo(1);
        assertThat(sheet.getInstinctModifier()).isEqualTo(1);
        assertThat(sheet.getAgilityMarked()).isTrue();
        assertThat(sheet.getStrengthMarked()).isTrue();
        assertThat(sheet.getFinesseMarked()).isTrue();
        assertThat(sheet.getInstinctMarked()).isTrue();
    }

    @Test
    void levelUp_duplicateBoostTraits_withOverlappingTraits_fails() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.AGILITY, Trait.STRENGTH))
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_TRAITS)
                                .traits(List.of(Trait.STRENGTH, Trait.FINESSE))
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("distinct across both BOOST_TRAITS");
    }

    @Test
    void levelUp_duplicateBoostProficiency_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.BOOST_PROFICIENCY).build(),
                        AdvancementChoice.builder().type(AdvancementType.BOOST_PROFICIENCY).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Exactly 2 advancement slots");
        assertThat(sheet.getProficiency()).isEqualTo(2);
    }

    @Test
    void levelUp_duplicateMulticlass_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);

        Class newClass1 = Class.builder().id(99L).name("Ranger").build();
        SubclassPath newPath1 = SubclassPath.builder().id(99L).name("Hunter").associatedClass(newClass1)
                .associatedDomains(Set.of()).build();
        SubclassCard foundationCard1 = SubclassCard.builder().id(40L).name("Hunter Foundation")
                .level(SubclassLevel.FOUNDATION).subclassPath(newPath1).build();

        Class newClass2 = Class.builder().id(100L).name("Bard").build();
        SubclassPath newPath2 = SubclassPath.builder().id(100L).name("Minstrel").associatedClass(newClass2)
                .associatedDomains(Set.of()).build();
        SubclassCard foundationCard2 = SubclassCard.builder().id(41L).name("Minstrel Foundation")
                .level(SubclassLevel.FOUNDATION).subclassPath(newPath2).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.MULTICLASS)
                                .subclassCardId(40L)
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.MULTICLASS)
                                .subclassCardId(41L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Exactly 2 advancement slots");
        assertThat(sheet.getSubclassCards()).doesNotContain(foundationCard1, foundationCard2);
    }

    @Test
    void levelUp_duplicateUpgradeSubclass_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(6);
        sheet.setProficiency(2);
        sheet.setMajorDamageThreshold(8);
        sheet.setSevereDamageThreshold(13);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.UPGRADE_SUBCLASS)
                                .subclassCardId(30L)
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.UPGRADE_SUBCLASS)
                                .subclassCardId(31L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_duplicateBoostEvasion_fails() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.BOOST_EVASION).build(),
                        AdvancementChoice.builder().type(AdvancementType.BOOST_EVASION).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_duplicateBoostExperiences_fails() {
        CharacterSheet sheet = buildSheet(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(10L, 11L))
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(12L, 13L))
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    @Test
    void levelUp_duplicateGainDomainCard_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(2);
        sheet.setMajorDamageThreshold(3);
        sheet.setSevereDamageThreshold(6);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.GAIN_DOMAIN_CARD)
                                .domainCardId(20L)
                                .build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.GAIN_DOMAIN_CARD)
                                .domainCardId(21L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exceeds tier limit");
    }

    // ==================== FEATURE_DOMAIN_CARD TESTS ====================

    @Test
    void levelUp_featureDomainCardAlongsideTwoPlayerAdvancements_addsUnequippedCardByDefault() {
        CharacterSheet sheet = buildSheetWithSubclassCards(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        DomainCard featureCard = buildDomainCard(50L, 2);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(domainCardRepository.findById(50L)).thenReturn(Optional.of(featureCard));
        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(50L)
                                .build()
                ))
                .build();

        levelUpService.levelUp(1L, request, authentication);

        ArgumentCaptor<CharacterSheetDomainCard> captor = ArgumentCaptor.forClass(CharacterSheetDomainCard.class);
        verify(characterSheetDomainCardRepository, atLeastOnce()).save(captor.capture());
        var saved = captor.getAllValues().stream()
                .filter(c -> c.getDomainCard().getId().equals(50L))
                .findFirst().orElseThrow();
        assertThat(saved.getEquipped()).isFalse();
    }

    @Test
    void levelUp_featureDomainCardDoesNotCountTowardGainDomainCardLimit() {
        CharacterSheet sheet = buildSheetWithSubclassCards(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        DomainCard playerCard = buildDomainCard(20L, 2);
        DomainCard featureCard = buildDomainCard(50L, 2);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> {
            CharacterAdvancementLog l = i.getArgument(0);
            l.setId(1L);
            return l;
        });
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
        when(domainCardRepository.findById(20L)).thenReturn(Optional.of(playerCard));
        when(domainCardRepository.findById(50L)).thenReturn(Optional.of(featureCard));
        when(characterSheetDomainCardRepository.save(any())).thenAnswer(i -> i.getArgument(0));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.GAIN_DOMAIN_CARD)
                                .domainCardId(20L)
                                .equipDomainCard(false)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(50L)
                                .build()
                ))
                .build();

        // Should not throw — FEATURE_DOMAIN_CARD is not counted toward GAIN_DOMAIN_CARD's 1-per-tier limit.
        levelUpService.levelUp(1L, request, authentication);

        verify(characterSheetDomainCardRepository, atLeast(2)).save(any());
    }

    @Test
    void levelUp_threePlayerAdvancements_fails() {
        CharacterSheet sheet = buildSheet(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder().type(AdvancementType.BOOST_EVASION).build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Exactly 2 advancement slots");
    }

    @Test
    void levelUp_onePlayerAdvancementPlusFeatureEntry_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(50L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Exactly 2 advancement slots");
    }

    @Test
    void levelUp_featureDomainCardFromInaccessibleDomain_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(3);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        Domain otherDomain = Domain.builder().id(999L).name("Forbidden").build();
        DomainCard featureCard = DomainCard.builder().id(50L).name("Forbidden Card")
                .associatedDomain(otherDomain).level(2).recallCost(0)
                .type(DomainCardType.SPELL).isOfficial(true).build();
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(domainCardRepository.findById(50L)).thenReturn(Optional.of(featureCard));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(50L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("accessible domain");
    }

    @Test
    void levelUp_featureDomainCardAboveNewLevel_fails() {
        CharacterSheet sheet = buildSheetWithSubclassCards(2);
        sheet.setMajorDamageThreshold(4);
        sheet.setSevereDamageThreshold(7);
        DomainCard featureCard = buildDomainCard(50L, 4); // allowed in tier 2, but the character only reaches level 3
        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(domainCardRepository.findById(50L)).thenReturn(Optional.of(featureCard));

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder()
                                .type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(50L)
                                .build()
                ))
                .build();

        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("level exceeds cap");
    }

    @Test
    void getLevelUpOptions_doesNotIncludeFeatureDomainCardAsAvailable() {
        CharacterSheet sheet = buildSheet(1);
        when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L)).thenReturn(List.of());
        when(characterSheetDomainCardRepository.countEquippedByCharacterSheetId(1L)).thenReturn(0L);

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getAvailableAdvancements())
                .noneMatch(a -> a.getType() == AdvancementType.FEATURE_DOMAIN_CARD);
    }

    @Test
    void undoLevelUp_removesFeatureDomainCard() throws Exception {
        CharacterSheet sheet = buildSheetWithSubclassCards(4);
        sheet.setMajorDamageThreshold(5);
        sheet.setSevereDamageThreshold(8);
        DomainCard featureCard = buildDomainCard(50L, 2);
        CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                .characterSheet(sheet).domainCard(featureCard).equipped(false).build();
        sheet.getCharacterSheetDomainCards().add(csdc);

        Map<String, Object> advData = new LinkedHashMap<>();
        advData.put("previousValues", Map.of(
                "proficiency", 1, "evasion", 10, "hitPointMax", 6, "stressMax", 6,
                "traitModifiers", Map.of("AGILITY", 0, "STRENGTH", 0, "FINESSE", 0,
                        "INSTINCT", 0, "PRESENCE", 0, "KNOWLEDGE", 0),
                "traitMarks", Map.of("AGILITY", false, "STRENGTH", false, "FINESSE", false,
                        "INSTINCT", false, "PRESENCE", false, "KNOWLEDGE", false),
                "experienceModifiers", Map.of()
        ));
        advData.put("previousDamageThresholds", Map.of("major", 4, "severe", 7));
        advData.put("advancements", List.of(
                Map.of("type", "GAIN_HP"),
                Map.of("type", "GAIN_STRESS"),
                Map.of("type", "FEATURE_DOMAIN_CARD", "domainCardId", 50, "equipped", false)
        ));
        String json = objectMapper.writeValueAsString(advData);

        CharacterAdvancementLog log = CharacterAdvancementLog.builder()
                .id(1L).characterSheet(sheet).fromLevel(3).toLevel(4).tier(2).advancementData(json).build();

        when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getCharacterSheetDomainCards())
                .noneMatch(c -> c.getDomainCard().getId().equals(50L));
    }

    // ==================== CUMULATIVE SLOT AND DOMAIN ACCESS TESTS ====================

    @Test
    void getLevelUpOptions_DescribesCostUsageAndLeftoverPicks() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(5));
        stubLogs(sheet,
                pastLevelUp(2, Map.of("type", "GAIN_HP"), Map.of("type", "BOOST_EVASION")),
                pastLevelUp(5, Map.of("type", "GAIN_HP"), Map.of("type", "GAIN_STRESS")));

        AvailableAdvancement hitPoints = optionOf(AdvancementType.GAIN_HP);
        assertThat(hitPoints.getCost()).isEqualTo(1);
        assertThat(hitPoints.getLimitPerTier()).isEqualTo(2);
        assertThat(hitPoints.getUsedInTier()).isEqualTo(1);
        assertThat(hitPoints.getRemaining()).isEqualTo(2);
        assertThat(hitPoints.getDescription()).isNotBlank();
        assertThat(hitPoints.getUnavailableReason()).isNull();
        assertThat(optionOf(AdvancementType.BOOST_PROFICIENCY).getCost()).isEqualTo(2);
    }

    @Test
    void getLevelUpOptions_ReportsCardLevelCaps() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(2));

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getDomainCardLevelCap()).isEqualTo(3);
        assertThat(response.getGainDomainCardLevelCap()).isEqualTo(3);
        assertThat(response.getGainDomainCardLevelCaps()).containsExactly(3);
        assertThat(response.getAccessibleDomainIds()).containsExactly(1L);
        assertThat(response.getDomainAccess()).containsExactly(new DomainAccessResponse(1L, 3));

        sheet.setLevel(9);
        assertThat(levelUpService.getLevelUpOptions(1L, authentication).getGainDomainCardLevelCap()).isEqualTo(10);
    }

    @Test
    void getLevelUpOptions_ExtraCardCapFollowsTheSlotsStillOpen() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(8));
        stubLogs(sheet, pastLevelUp(8, Map.of("type", "GAIN_DOMAIN_CARD", "domainCardId", 60), Map.of("type", "GAIN_HP")));
        when(domainCardRepository.findAllById(List.of(60L))).thenReturn(List.of(buildDomainCard(60L, 8)));

        // The level 8 card can only have used the tier 4 slot, so the tier 3 slot is next.
        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);
        assertThat(response.getGainDomainCardLevelCap()).isEqualTo(7);
        assertThat(response.getGainDomainCardLevelCaps()).containsExactly(7, 4);
    }

    @Test
    void getLevelUpOptions_WithNoExtraCardSlotOpen_ReportsNoCaps() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(3));
        stubLogs(sheet, pastLevelUp(3, Map.of("type", "GAIN_DOMAIN_CARD", "domainCardId", 60), Map.of("type", "GAIN_HP")));

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getGainDomainCardLevelCap()).isNull();
        assertThat(response.getGainDomainCardLevelCaps()).isEmpty();
    }

    @Test
    void getLevelUpOptions_AfterMulticlassing_CapsOnlyTheChosenDomainAtHalfLevel() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(6));
        sheet.getSubclassCards().add(buildRangerFoundation());
        stubLogs(sheet, pastLevelUp(5, Map.of("type", "MULTICLASS", "subclassCardId", 40, "multiclassDomainId", 2)));

        LevelUpOptionsResponse response = levelUpService.getLevelUpOptions(1L, authentication);

        assertThat(response.getDomainAccess())
                .containsExactly(new DomainAccessResponse(1L, 7), new DomainAccessResponse(2L, 4));
        assertThat(optionOf(AdvancementType.MULTICLASS).getUnavailableReason()).isEqualTo("You have already multiclassed");
        assertThat(optionOf(AdvancementType.UPGRADE_SUBCLASS).getUnavailableReason()).isEqualTo("Multiclassing used this option");
    }

    @Test
    void levelUp_UsesAnOptionLeftOverFromAnEarlierTier() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(5));
        sheet.setEvasion(10);
        stubApply();

        levelUpService.levelUp(1L, requestOf(choice(AdvancementType.BOOST_EVASION), choice(AdvancementType.BOOST_EVASION)), authentication);

        assertThat(sheet.getEvasion()).isEqualTo(12);
    }

    @Test
    void levelUp_SecondMulticlassInALaterTier_fails() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(8));
        sheet.getSubclassCards().add(buildRangerFoundation());
        stubLogs(sheet, pastLevelUp(5, Map.of("type", "MULTICLASS", "subclassCardId", 40, "multiclassDomainId", 2)));

        assertRejected(requestOf(multiclassInto(2L)), "already multiclassed");
    }

    @Test
    void levelUp_MulticlassWithoutADomain_fails() {
        stubSheet(buildSheetWithSubclassCards(6));

        assertRejected(requestOf(multiclassInto(null)), "requires a multiclassDomainId");
    }

    @Test
    void levelUp_MulticlassDomainOutsideTheNewClass_fails() {
        stubSheet(buildSheetWithSubclassCards(6));
        stubRanger();

        assertRejected(requestOf(multiclassInto(999L)), "does not belong to the new class");
    }

    @Test
    void levelUp_MulticlassDomainAlreadyAccessible_fails() {
        stubSheet(buildSheetWithSubclassCards(6));
        stubRanger();

        assertRejected(requestOf(multiclassInto(1L)), "already has access");
    }

    @Test
    void levelUp_CardFromTheNewMulticlassDomain_isAllowedUpToHalfTheNewLevel() throws Exception {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(6));
        stubRanger();
        stubCard(cardIn(2L, 71L, 4)); // half of level 7, rounded up
        stubApply();
        LevelUpRequest request = requestOf(multiclassInto(2L));
        request.setNewDomainCardId(71L);

        levelUpService.levelUp(1L, request, authentication);

        ArgumentCaptor<CharacterAdvancementLog> saved = ArgumentCaptor.forClass(CharacterAdvancementLog.class);
        verify(characterAdvancementLogRepository).save(saved.capture());
        assertThat(objectMapper.readTree(saved.getValue().getAdvancementData())
                .at("/advancements/0/multiclassDomainId").asLong()).isEqualTo(2L);

        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(saved.getValue()));
        stubLogs(sheet, saved.getValue());
        levelUpService.undoLevelUp(1L, authentication);
        assertThat(sheet.getLevel()).isEqualTo(6);
        assertThat(sheet.getSubclassCards()).extracting(SubclassCard::getId).containsExactly(10L);
    }

    @Test
    void levelUp_CardFromTheNewMulticlassDomainAboveHalfLevel_fails() {
        stubSheet(buildSheetWithSubclassCards(6));
        stubRanger();
        stubCard(cardIn(2L, 71L, 5));
        LevelUpRequest request = requestOf(multiclassInto(2L));
        request.setNewDomainCardId(71L);

        assertRejected(request, "level exceeds cap of 4");
    }

    @Test
    void levelUp_CardFromTheUnchosenDomainOfTheNewClass_fails() {
        stubSheet(buildSheetWithSubclassCards(6));
        stubRanger();
        stubCard(cardIn(3L, 71L, 1));
        LevelUpRequest request = requestOf(multiclassInto(2L));
        request.setNewDomainCardId(71L);

        assertRejected(request, "accessible domain");
    }

    @Test
    void levelUp_SpecializationThenMasteryInOneLevel_succeedsAndUndoes() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(8));
        stubUpgradeCards(sheet);
        stubApply();

        levelUpService.levelUp(1L, requestOf(upgradeTo(30L), upgradeTo(31L)), authentication);

        assertThat(sheet.getSubclassCards()).extracting(SubclassCard::getId).containsExactlyInAnyOrder(10L, 30L, 31L);

        ArgumentCaptor<CharacterAdvancementLog> saved = ArgumentCaptor.forClass(CharacterAdvancementLog.class);
        verify(characterAdvancementLogRepository).save(saved.capture());
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(saved.getValue()));
        levelUpService.undoLevelUp(1L, authentication);
        assertThat(sheet.getSubclassCards()).extracting(SubclassCard::getId).containsExactly(10L);
    }

    @Test
    void levelUp_MasteryListedBeforeSpecialization_fails() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(8));
        stubUpgradeCards(sheet);

        assertRejected(requestOf(upgradeTo(31L), upgradeTo(30L)), "not the next level");
    }

    @Test
    void levelUp_MasteryAlreadyHeld_cannotBeTakenAgain() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(8));
        SubclassPath path = sheet.getSubclassCards().iterator().next().getSubclassPath();
        SubclassCard mastery = buildSubclassCard(31L, SubclassLevel.MASTERY, path);
        sheet.getSubclassCards().add(buildSubclassCard(30L, SubclassLevel.SPECIALIZATION, path));
        sheet.getSubclassCards().add(mastery);
        when(subclassCardRepository.findById(31L)).thenReturn(Optional.of(mastery));

        assertRejected(requestOf(upgradeTo(31L), choice(AdvancementType.GAIN_HP)), "not the next level");
    }

    @Test
    void levelUp_ExtraCardsMustFitTheOpenSlots() {
        stubSheet(buildSheetWithSubclassCards(8));
        stubCard(cardIn(1L, 71L, 8));
        stubCard(cardIn(1L, 72L, 9));

        // Only the tier 4 slot takes cards above level 7.
        assertRejected(requestOf(extraCard(71L), extraCard(72L)), "level exceeds cap of 7");
    }

    @Test
    void levelUp_ExtraCardsAreMatchedToSlotsInAnyOrder() {
        stubSheet(buildSheetWithSubclassCards(8));
        stubCard(cardIn(1L, 71L, 7));
        stubCard(cardIn(1L, 72L, 9));
        stubApply();

        levelUpService.levelUp(1L, requestOf(extraCard(71L), extraCard(72L)), authentication);

        verify(characterSheetDomainCardRepository, times(2)).save(any());
    }

    @Test
    void levelUp_SameCardChosenTwice_fails() {
        stubSheet(buildSheetWithSubclassCards(3));
        stubCard(cardIn(1L, 71L, 2));
        LevelUpRequest request = requestOf(extraCard(71L), choice(AdvancementType.GAIN_HP));
        request.setNewDomainCardId(71L);

        assertRejected(request, "chosen more than once");
    }

    @Test
    void levelUp_CardAlreadyOwned_fails() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(3));
        DomainCard owned = cardIn(1L, 71L, 2);
        stubCard(owned);
        stubOwned(sheet, owned);
        LevelUpRequest request = requestOf(choice(AdvancementType.GAIN_STRESS), choice(AdvancementType.GAIN_HP));
        request.setNewDomainCardId(71L);

        assertRejected(request, "already owns");
    }

    @Test
    void levelUp_EndOfLevelCardAboveNewLevel_fails() {
        stubSheet(buildSheetWithSubclassCards(2));
        stubCard(cardIn(1L, 71L, 4)); // allowed in tier 2, but the character only reaches level 3
        LevelUpRequest request = requestOf(choice(AdvancementType.GAIN_STRESS), choice(AdvancementType.GAIN_HP));
        request.setNewDomainCardId(71L);

        assertRejected(request, "level exceeds cap of 3");
    }

    @Test
    void levelUp_ExtraCardFromTheMulticlassDomainAboveHalfLevel_fails() {
        stubMulticlassedSheet();
        stubCard(cardIn(2L, 71L, 5));

        assertRejected(requestOf(extraCard(71L), choice(AdvancementType.GAIN_HP)), "level exceeds cap of 4");
    }

    @Test
    void levelUp_TradedInCardFromTheMulticlassDomainAboveHalfLevel_fails() {
        CharacterSheet sheet = stubMulticlassedSheet();
        lenient().when(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(1L, 70L))
                .thenReturn(Optional.of(CharacterSheetDomainCard.builder()
                        .characterSheet(sheet).domainCard(cardIn(1L, 70L, 6)).equipped(false).build()));
        stubCard(cardIn(2L, 71L, 5));

        assertRejected(tradeRequest(trade(List.of(70L), List.of(71L))), "level exceeds cap of 4");
    }

    @Test
    void levelUp_TradeForAHigherLevelCard_fails() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(3));
        stubOwned(sheet, cardIn(1L, 70L, 1));
        stubCard(cardIn(1L, 71L, 2));

        assertRejected(tradeRequest(trade(List.of(70L), List.of(71L))), "cannot be higher");
    }

    @Test
    void levelUp_TradeOfSeveralCards_fails() {
        stubSheet(buildSheetWithSubclassCards(3));

        assertRejected(tradeRequest(trade(List.of(70L, 72L), List.of(71L, 73L))), "one card for one card");
    }

    @Test
    void levelUp_MoreThanOneTrade_fails() {
        stubSheet(buildSheetWithSubclassCards(3));

        assertRejected(tradeRequest(trade(List.of(70L), List.of(71L)), trade(List.of(72L), List.of(73L))),
                "Only one domain card trade");
    }

    @Test
    void levelUp_BoostExperiencesWithTheSameExperienceTwice_fails() {
        stubSheet(buildSheet(3));

        assertRejected(requestOf(
                AdvancementChoice.builder().type(AdvancementType.BOOST_EXPERIENCES).experienceIds(List.of(5L, 5L)).build(),
                choice(AdvancementType.GAIN_HP)), "two different experiences");
    }

    @Test
    void levelUp_BoostTraitsWithTheSameTraitTwice_fails() {
        stubSheet(buildSheet(3));

        assertRejected(requestOf(
                AdvancementChoice.builder().type(AdvancementType.BOOST_TRAITS)
                        .traits(List.of(Trait.AGILITY, Trait.AGILITY)).build(),
                choice(AdvancementType.GAIN_HP)), "two different traits");
    }

    @Test
    void undoLevelUp_UnequippedCardGoesBackToWhereItWas() {
        assertThat(isEquippedAfterLevelUpAndUndo(true)).isTrue();
        assertThat(isEquippedAfterLevelUpAndUndo(false)).isFalse();
    }

    /** Levels up naming an owned card as unequipDomainCardId, undoes it, and reports the card's state. */
    private boolean isEquippedAfterLevelUpAndUndo(boolean equippedBefore) {
        clearInvocations(characterAdvancementLogRepository);
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(3));
        CharacterSheetDomainCard owned = CharacterSheetDomainCard.builder()
                .characterSheet(sheet).domainCard(buildDomainCard(70L, 1)).equipped(equippedBefore).build();
        sheet.getCharacterSheetDomainCards().add(owned);
        when(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(1L, 70L))
                .thenReturn(Optional.of(owned));
        stubApply();
        LevelUpRequest request = requestOf(choice(AdvancementType.GAIN_HP), choice(AdvancementType.GAIN_STRESS));
        request.setUnequipDomainCardId(70L);

        levelUpService.levelUp(1L, request, authentication);
        assertThat(owned.getEquipped()).isFalse();

        ArgumentCaptor<CharacterAdvancementLog> saved = ArgumentCaptor.forClass(CharacterAdvancementLog.class);
        verify(characterAdvancementLogRepository).save(saved.capture());
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, sheet.getLevel()))
                .thenReturn(List.of(saved.getValue()));
        levelUpService.undoLevelUp(1L, authentication);
        return owned.getEquipped();
    }

    @Test
    void undoLevelUp_OldLogWithTwoProficiencyBoosts_reversesBoth() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(6));
        sheet.setProficiency(5);
        stubUndo(pastLevelUp(6, Map.of("type", "BOOST_PROFICIENCY"), Map.of("type", "BOOST_PROFICIENCY")));

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getProficiency()).isEqualTo(3);
    }

    @Test
    void undoLevelUp_OldLogWithTwoMulticlasses_removesBoth() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(6));
        SubclassPath path = buildRangerFoundation().getSubclassPath();
        sheet.getSubclassCards().add(buildSubclassCard(40L, SubclassLevel.FOUNDATION, path));
        sheet.getSubclassCards().add(buildSubclassCard(41L, SubclassLevel.FOUNDATION, path));
        stubUndo(pastLevelUp(6, Map.of("type", "MULTICLASS", "subclassCardId", 40),
                Map.of("type", "MULTICLASS", "subclassCardId", 41)));

        levelUpService.undoLevelUp(1L, authentication);

        assertThat(sheet.getSubclassCards()).extracting(SubclassCard::getId).containsExactly(10L);
    }

    // ==================== HELPER METHODS ====================

    private CharacterSheet stubSheet(CharacterSheet sheet) {
        lenient().when(characterSheetRepository.findActiveById(1L)).thenReturn(Optional.of(sheet));
        lenient().when(characterSheetRepository.findActiveByIdForUpdate(1L)).thenReturn(Optional.of(sheet));
        return sheet;
    }

    /** Stubs what a successful level-up saves and returns. */
    private void stubApply() {
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterAdvancementLogRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(characterSheetService.toResponse(any(), any())).thenReturn(CharacterSheetResponse.builder().build());
    }

    private void stubUndo(CharacterAdvancementLog log) {
        lenient().when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(1L))
                .thenReturn(List.of(log));
        when(characterAdvancementLogRepository.findByCharacterSheetIdAndToLevelOrderByIdDesc(1L, log.getToLevel())).thenReturn(List.of(log));
        when(characterSheetRepository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void stubLogs(CharacterSheet sheet, CharacterAdvancementLog... logs) {
        when(characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(sheet.getId()))
                .thenReturn(List.of(logs));
    }

    @SafeVarargs
    private CharacterAdvancementLog pastLevelUp(int toLevel, Map<String, Object>... advancements) {
        try {
            return CharacterAdvancementLog.builder().id((long) toLevel)
                    .fromLevel(toLevel - 1).toLevel(toLevel).tier(levelUpService.getTierForLevel(toLevel))
                    .advancementData(objectMapper.writeValueAsString(Map.of("advancements", List.of(advancements))))
                    .build();
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private AvailableAdvancement optionOf(AdvancementType type) {
        return levelUpService.getLevelUpOptions(1L, authentication).getAvailableAdvancements().stream()
                .filter(option -> option.getType() == type).findFirst().orElseThrow();
    }

    private void assertRejected(LevelUpRequest request, String message) {
        assertThatThrownBy(() -> levelUpService.levelUp(1L, request, authentication))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    private LevelUpRequest requestOf(AdvancementChoice... choices) {
        return LevelUpRequest.builder().advancements(List.of(choices)).build();
    }

    private LevelUpRequest tradeRequest(DomainCardTradeRequest... trades) {
        LevelUpRequest request = requestOf(choice(AdvancementType.GAIN_HP), choice(AdvancementType.GAIN_STRESS));
        request.setTrades(List.of(trades));
        return request;
    }

    private DomainCardTradeRequest trade(List<Long> outIds, List<Long> inIds) {
        return DomainCardTradeRequest.builder().tradeOutCardIds(outIds).tradeInCardIds(inIds).build();
    }

    private AdvancementChoice choice(AdvancementType type) {
        return AdvancementChoice.builder().type(type).build();
    }

    private AdvancementChoice upgradeTo(Long subclassCardId) {
        return AdvancementChoice.builder().type(AdvancementType.UPGRADE_SUBCLASS).subclassCardId(subclassCardId).build();
    }

    private AdvancementChoice extraCard(Long domainCardId) {
        return AdvancementChoice.builder().type(AdvancementType.GAIN_DOMAIN_CARD).domainCardId(domainCardId).build();
    }

    private AdvancementChoice multiclassInto(Long domainId) {
        return AdvancementChoice.builder().type(AdvancementType.MULTICLASS)
                .subclassCardId(40L).multiclassDomainId(domainId).build();
    }

    /** A foundation card of a class with domains 1 (shared with the Wizard), 2 and 3. */
    private SubclassCard buildRangerFoundation() {
        SubclassPath path = SubclassPath.builder().id(99L).name("Hunter")
                .associatedClass(Class.builder().id(99L).name("Ranger").build())
                .associatedDomains(Set.of(
                        Domain.builder().id(1L).name("Arcana").build(),
                        Domain.builder().id(2L).name("Sage").build(),
                        Domain.builder().id(3L).name("Bone").build()))
                .build();
        return buildSubclassCard(40L, SubclassLevel.FOUNDATION, path);
    }

    /** A level 6 Wizard who multiclassed into Ranger at level 5 and chose domain 2. */
    private CharacterSheet stubMulticlassedSheet() {
        CharacterSheet sheet = stubSheet(buildSheetWithSubclassCards(6));
        sheet.getSubclassCards().add(buildRangerFoundation());
        stubLogs(sheet, pastLevelUp(5, Map.of("type", "MULTICLASS", "subclassCardId", 40, "multiclassDomainId", 2)));
        return sheet;
    }

    private void stubRanger() {
        when(subclassCardRepository.findById(40L)).thenReturn(Optional.of(buildRangerFoundation()));
    }

    private void stubUpgradeCards(CharacterSheet sheet) {
        SubclassPath path = sheet.getSubclassCards().iterator().next().getSubclassPath();
        lenient().when(subclassCardRepository.findById(30L))
                .thenReturn(Optional.of(buildSubclassCard(30L, SubclassLevel.SPECIALIZATION, path)));
        lenient().when(subclassCardRepository.findById(31L))
                .thenReturn(Optional.of(buildSubclassCard(31L, SubclassLevel.MASTERY, path)));
    }

    private DomainCard cardIn(Long domainId, Long cardId, int level) {
        return DomainCard.builder().id(cardId).name("Card " + cardId).level(level)
                .associatedDomain(Domain.builder().id(domainId).name("Domain " + domainId).build()).build();
    }

    private void stubCard(DomainCard card) {
        when(domainCardRepository.findById(card.getId())).thenReturn(Optional.of(card));
    }

    private void stubOwned(CharacterSheet sheet, DomainCard card) {
        when(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(1L, card.getId()))
                .thenReturn(Optional.of(CharacterSheetDomainCard.builder()
                        .characterSheet(sheet).domainCard(card).equipped(false).build()));
    }

    private CharacterSheet buildSheet(int level) {
        return CharacterSheet.builder()
                .id(1L)
                .name("Test Character")
                .level(level)
                .proficiency(0)
                .evasion(10)
                .armorMax(5)
                .armorMarked(0)
                .majorDamageThreshold(3)
                .severeDamageThreshold(6)
                .agilityModifier(0).agilityMarked(false)
                .strengthModifier(0).strengthMarked(false)
                .finesseModifier(0).finesseMarked(false)
                .instinctModifier(0).instinctMarked(false)
                .presenceModifier(0).presenceMarked(false)
                .knowledgeModifier(0).knowledgeMarked(false)
                .hitPointMax(6).hitPointMarked(0)
                .stressMax(6).stressMarked(0)
                .hopeMax(3).hopeMarked(0)
                .gold(50)
                .owner(testOwner)
                .subclassCards(new HashSet<>())
                .experiences(new HashSet<>())
                .domainCards(new HashSet<>())
                .communityCards(new HashSet<>())
                .ancestryCards(new HashSet<>())
                .characterSheetWeapons(new HashSet<>())
                .characterSheetArmors(new HashSet<>())
                .characterSheetLoot(new HashSet<>())
                .companions(new HashSet<>())
                .characterSheetDomainCards(new HashSet<>())
                .advancementLogs(new HashSet<>())
                .build();
    }

    /**
     * Builds a sheet whose class carries the Brawler "Combo Strike" feature, which is what grants
     * the Combo Die that UPGRADE_COMBO_DIE steps up.
     */
    private CharacterSheet buildBrawlerSheet(int level) {
        return buildBrawlerSheet(level, "Combo Strike");
    }

    private CharacterSheet buildBrawlerSheet(int level, String featureName) {
        CharacterSheet sheet = buildSheet(level);
        Feature comboStrike = Feature.builder().id(70L).name(featureName)
                .featureType(FeatureType.CLASS).build();
        Class brawler = Class.builder().id(7L).name("Brawler")
                .classFeatures(new HashSet<>(Set.of(comboStrike))).build();
        SubclassPath path = SubclassPath.builder().id(7L).name("Juggernaut")
                .associatedClass(brawler).associatedDomains(Set.of()).build();
        sheet.getSubclassCards().add(SubclassCard.builder().id(70L).name("Juggernaut Foundation")
                .level(SubclassLevel.FOUNDATION).subclassPath(path).build());
        return sheet;
    }

    private CharacterSheet buildSheetWithSubclassCards(int level) {
        CharacterSheet sheet = buildSheet(level);
        Domain domain = Domain.builder().id(1L).name("Arcana").build();
        Class cls = Class.builder().id(1L).name("Wizard").build();
        SubclassPath path = SubclassPath.builder().id(1L).name("Pyromancer")
                .associatedClass(cls).associatedDomains(Set.of(domain)).build();
        SubclassCard foundationCard = SubclassCard.builder().id(10L).name("Pyromancer Foundation")
                .level(SubclassLevel.FOUNDATION).subclassPath(path).build();
        sheet.getSubclassCards().add(foundationCard);
        return sheet;
    }

    private DomainCard buildDomainCard(Long id, int level) {
        Domain domain = Domain.builder().id(1L).name("Arcana").build();
        return DomainCard.builder().id(id).name("Test Card " + id)
                .associatedDomain(domain).level(level).recallCost(0)
                .type(DomainCardType.SPELL).isOfficial(true).build();
    }

    private SubclassCard buildSubclassCard(Long id, SubclassLevel level, SubclassPath path) {
        return SubclassCard.builder().id(id).name("Subclass " + id)
                .level(level).subclassPath(path).build();
    }
}
