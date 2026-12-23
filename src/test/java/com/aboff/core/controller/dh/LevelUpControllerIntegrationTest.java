package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.AdvancementChoice;
import com.aboff.core.model.dto.dh.request.CompanionExperienceGrant;
import com.aboff.core.model.dto.dh.request.CompanionTrainingChoice;
import com.aboff.core.model.dto.dh.request.DomainCardTradeRequest;
import com.aboff.core.model.dto.dh.request.LevelUpRequest;
import com.aboff.core.model.entity.ActiveToken;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.*;
import com.aboff.core.model.entity.dh.Class;
import com.aboff.core.model.enums.*;
import com.aboff.core.repository.ActiveTokenRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.*;
import com.aboff.core.security.JwtTokenProvider;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for LevelUp endpoints on CharacterSheetController.
 * Tests level-up options, level-up execution, undo, and access control.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class LevelUpControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    private ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ActiveTokenRepository activeTokenRepository;

    @Autowired
    private CharacterSheetRepository characterSheetRepository;

    @Autowired
    private ExperienceRepository experienceRepository;

    @Autowired
    private DomainCardRepository domainCardRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private SubclassCardRepository subclassCardRepository;

    @Autowired
    private SubclassPathRepository subclassPathRepository;

    @Autowired
    private ClassRepository classRepository;

    @Autowired
    private CharacterSheetDomainCardRepository characterSheetDomainCardRepository;

    @Autowired
    private CharacterAdvancementLogRepository characterAdvancementLogRepository;

    @Autowired
    private CompanionRepository companionRepository;

    @Autowired
    private CompanionTrainingRepository companionTrainingRepository;

    @Autowired
    private FeatureRepository featureRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private User player1;
    private User player2;
    private User moderator;
    private String player1Token;
    private String player2Token;
    private String moderatorToken;
    private CharacterSheet testSheet;
    private Expansion testExpansion;
    private Domain testDomain;
    private Class testClass;
    private SubclassPath testPath;

    @BeforeEach
    void setUp() {
        player1 = createUserWithRole("player1", "player1@example.com", Role.USER);
        player2 = createUserWithRole("player2", "player2@example.com", Role.USER);
        moderator = createUserWithRole("moderator", "moderator@example.com", Role.MODERATOR);

        player1Token = jwtTokenProvider.generateToken(player1);
        player2Token = jwtTokenProvider.generateToken(player2);
        moderatorToken = jwtTokenProvider.generateToken(moderator);

        storeTokenInDatabase(player1.getId(), player1Token);
        storeTokenInDatabase(player2.getId(), player2Token);
        storeTokenInDatabase(moderator.getId(), moderatorToken);

        // Set up game content
        testExpansion = expansionRepository.save(Expansion.builder()
                .name("Core Rules").isPublished(true).build());
        testDomain = domainRepository.save(Domain.builder()
                .name("Arcana").expansion(testExpansion).isOfficial(true).build());
        testClass = classRepository.save(Class.builder()
                .name("Wizard").expansion(testExpansion).startingEvasion(8).startingHitPoints(6).isOfficial(true).build());
        testPath = subclassPathRepository.save(SubclassPath.builder()
                .name("Pyromancer").associatedClass(testClass).expansion(testExpansion)
                .associatedDomains(Set.of(testDomain)).build());

        SubclassCard foundationCard = subclassCardRepository.save(SubclassCard.builder()
                .name("Pyromancer Foundation").level(SubclassLevel.FOUNDATION)
                .subclassPath(testPath).expansion(testExpansion).isOfficial(true).build());

        testSheet = createCharacterSheet("Gandalf", "he/him", 1, player1);
        testSheet.getSubclassCards().add(foundationCard);
        testSheet = characterSheetRepository.save(testSheet);
    }

    // ==================== GET LEVEL-UP OPTIONS TESTS ====================

    @Test
    void getLevelUpOptions_Level1Character_ReturnsCorrectStructure() throws Exception {
        mockMvc.perform(get("/api/dh/character-sheets/{id}/level-up-options", testSheet.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentLevel").value(1))
                .andExpect(jsonPath("$.nextLevel").value(2))
                .andExpect(jsonPath("$.currentTier").value(1))
                .andExpect(jsonPath("$.nextTier").value(2))
                .andExpect(jsonPath("$.tierTransition").value(true))
                .andExpect(jsonPath("$.availableAdvancements").isArray())
                .andExpect(jsonPath("$.maxEquippedDomainCards").value(5));
    }

    // ==================== LEVEL-UP TESTS ====================

    @Test
    void levelUp_NonTierBoundary_ReturnsUpdatedSheetAtLevel3() throws Exception {
        // First level up to 2 (tier boundary)
        testSheet.setLevel(2);
        testSheet = characterSheetRepository.save(testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(3))
                .andExpect(jsonPath("$.advancementLogId").isNumber())
                .andExpect(jsonPath("$.appliedChanges").isArray());
    }

    @Test
    void levelUp_TierBoundary_CreatesExperienceAndIncrementsProficiency() throws Exception {
        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Survived the dragon attack")
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(2));
    }

    @Test
    void levelUp_WithInvalidAdvancements_Returns400() throws Exception {
        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                        // Only 1 advancement - should fail
                ))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void levelUp_AtMaxLevel_Returns400() throws Exception {
        testSheet.setLevel(10);
        testSheet = characterSheetRepository.save(testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void levelUpThenUndo_MulticlassWithCardFromItsDomain_RoundTripsThroughRealDatabase() throws Exception {
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        SubclassCard warden = saveFoundation("Warden", saveClass("Druid"), testDomain, sage);
        DomainCard sageCard = saveDomainCard("Sage Card", sage, 3);
        LevelUpRequest request = multiclassRequest(warden, sage);
        request.setNewDomainCardId(sageCard.getId());

        postLevelUp(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(6));
        flushAndClear();

        getOptions()
                .andExpect(jsonPath("$.domainCardLevelCap").value(7))
                .andExpect(jsonPath("$.gainDomainCardLevelCap").value(7))
                .andExpect(jsonPath("$.gainDomainCardLevelCaps[0]").value(7))
                .andExpect(jsonPath("$.gainDomainCardLevelCaps[1]").value(4))
                .andExpect(jsonPath("$.domainAccess.length()").value(2))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + sage.getId() + ")].maxLevel").value(4))
                .andExpect(jsonPath("$.availableAdvancements[?(@.type == 'MULTICLASS')].remaining").value(0))
                .andExpect(jsonPath("$.availableAdvancements[?(@.type == 'MULTICLASS')].unavailableReason")
                        .value("You have already multiclassed"));
        assertThat(characterSheetDomainCardRepository.findByCharacterSheetId(testSheet.getId())).hasSize(1);
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk()).andExpect(jsonPath("$.level").value(5));
        flushAndClear();

        assertThat(characterSheetDomainCardRepository.findByCharacterSheetId(testSheet.getId())).isEmpty();
        getOptions()
                .andExpect(jsonPath("$.accessibleDomainIds.length()").value(1))
                .andExpect(jsonPath("$.availableAdvancements[?(@.type == 'MULTICLASS')].remaining").value(1));
    }

    // ==================== SHEETS EDITED BY HAND ====================

    @Test
    void levelUp_AfterTheLevelWasLoweredByHand_OnlyCountsLevelsTheCharacterStillHas() throws Exception {
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        SubclassCard warden = saveFoundation("Warden", saveClass("Druid"), testDomain, sage);
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();

        removeSubclassCardByHand(warden);
        setLevelByHand(5);
        expectMulticlassRemaining(1);
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();
        expectMulticlassRemaining(0);

        undoLastLevelUp().andExpect(status().isOk()).andExpect(jsonPath("$.level").value(5));
        flushAndClear();
        expectMulticlassRemaining(1);

        // The first, replaced level-up to 6 must not come back, neither as history nor for undo.
        setLevelByHand(6);
        expectMulticlassRemaining(1);
        undoLastLevelUp().andExpect(status().isBadRequest());
    }

    @Test
    void undoLevelUp_AfterTheLevelWasLoweredByHand_UndoesTheCurrentLevel() throws Exception {
        setLevelByHand(2);
        postLevelUp(basicRequest()).andExpect(status().isOk());
        flushAndClear();
        postLevelUp(requestOf(AdvancementType.BOOST_EVASION, AdvancementType.GAIN_HP)).andExpect(status().isOk());
        flushAndClear();
        setLevelByHand(3);

        undoLastLevelUp().andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(2))
                .andExpect(jsonPath("$.stressMax").value(6))
                .andExpect(jsonPath("$.evasion").value(11)); // the level 4 boost is not touched
    }

    @Test
    void getLevelUpOptions_AfterSwappingTheMulticlassSubclassByHand_KeepsTheMulticlassLimits() throws Exception {
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        Domain bone = saveDomain("Bone");
        Class druid = saveClass("Druid");
        SubclassCard warden = saveFoundation("Warden", druid, sage, bone);
        SubclassCard renewal = saveFoundation("Renewal", druid, sage, bone);
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();

        removeSubclassCardByHand(warden);
        CharacterSheet sheet = characterSheetRepository.findById(testSheet.getId()).orElseThrow();
        sheet.getSubclassCards().add(subclassCardRepository.findById(renewal.getId()).orElseThrow());
        flushAndClear();

        getOptions()
                .andExpect(jsonPath("$.domainAccess.length()").value(2))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + sage.getId() + ")].maxLevel").value(4))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + testDomain.getId() + ")].maxLevel").value(7));
    }

    @Test
    void levelLoweredByHand_WithTheMulticlassCardKept_KeepsTheMulticlassLimits() throws Exception {
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        SubclassCard warden = saveFoundation("Warden", saveClass("Druid"), testDomain, sage, saveDomain("Bone"));
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();

        setLevelByHand(5);
        expectOnlyMulticlassDomain(sage, 3);

        postLevelUp(basicRequest()).andExpect(status().isOk());
        flushAndClear();
        expectOnlyMulticlassDomain(sage, 4);

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        expectOnlyMulticlassDomain(sage, 3);

        removeSubclassCardByHand(warden);
        expectMulticlassRemaining(1);
    }

    @Test
    void sheetRebuiltByHandAsTheMulticlassClass_TreatsThatClassAsOriginal() throws Exception {
        SubclassCard wizardFoundation = testSheet.getSubclassCards().iterator().next();
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        SubclassCard warden = saveFoundation("Warden", saveClass("Druid"), sage, saveDomain("Bone"));
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();
        removeSubclassCardByHand(wizardFoundation);
        setLevelByHand(1);

        getOptions()
                .andExpect(jsonPath("$.domainAccess.length()").value(2))
                .andExpect(jsonPath("$.domainAccess[0].maxLevel").value(2))
                .andExpect(jsonPath("$.domainAccess[1].maxLevel").value(2));
        setLevelByHand(4);
        expectMulticlassRemaining(1);

        // Multiclassing from here makes only the new class a multiclass.
        LevelUpRequest request = multiclassRequest(wizardFoundation, testDomain);
        request.setNewExperienceDescription("Started over");
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        expectMulticlassRemaining(0);
        getOptions()
                .andExpect(jsonPath("$.domainAccess.length()").value(3))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + sage.getId() + ")].maxLevel").value(6))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + testDomain.getId() + ")].maxLevel").value(3));
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        assertThat(heldSubclassCardIds()).containsExactly(warden.getId());

        // Undoing the old multiclass entry must not take away the only class.
        setLevelByHand(6);
        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        assertThat(heldSubclassCardIds()).containsExactly(warden.getId());
    }

    @Test
    void undoLevelUp_AfterSwappingTheMulticlassSubclassByHand_RemovesTheWholeClass() throws Exception {
        setLevelByHand(5);
        Domain sage = saveDomain("Sage");
        Class druid = saveClass("Druid");
        SubclassCard warden = saveFoundation("Warden", druid, sage);
        SubclassCard renewal = saveFoundation("Renewal", druid, sage);
        postLevelUp(multiclassRequest(warden, sage)).andExpect(status().isOk());
        flushAndClear();
        removeSubclassCardByHand(warden);
        characterSheetRepository.findById(testSheet.getId()).orElseThrow()
                .getSubclassCards().add(subclassCardRepository.findById(renewal.getId()).orElseThrow());
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();

        getOptions().andExpect(jsonPath("$.accessibleDomainIds.length()").value(1));
        expectMulticlassRemaining(1);
    }

    @Test
    void undoLevelUp_WhenTheTradedCardWasAddedBackByHand_LeavesItAsItIs() throws Exception {
        List<DomainCard> owned = equipFiveCards();
        DomainCard tradedOut = owned.getFirst();
        LevelUpRequest request = basicRequest();
        request.setTrades(List.of(DomainCardTradeRequest.builder()
                .tradeOutCardIds(List.of(tradedOut.getId()))
                .tradeInCardIds(List.of(saveDomainCard("Traded In").getId())).build()));
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        characterSheetDomainCardRepository.save(CharacterSheetDomainCard.builder()
                .characterSheet(characterSheetRepository.getReferenceById(testSheet.getId()))
                .domainCard(tradedOut).equipped(false).build());
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();

        assertThat(characterSheetDomainCardRepository.findByCharacterSheetId(testSheet.getId()).stream()
                .map(card -> card.getDomainCard().getId()).toList())
                .containsExactlyInAnyOrderElementsOf(owned.stream().map(DomainCard::getId).toList());
        assertThat(equippedCardIds()).hasSize(4).doesNotContain(tradedOut.getId());
    }

    @Test
    void undoLevelUp_WhenTheFreedSlotWasFilledByHand_KeepsTheUnequippedCardInTheVault() throws Exception {
        List<DomainCard> owned = equipFiveCards();
        DomainCard gained = saveDomainCard("Gained");
        LevelUpRequest request = basicRequest();
        request.setNewDomainCardId(gained.getId());
        request.setEquipNewDomainCard(true);
        request.setUnequipDomainCardId(owned.getFirst().getId());
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        assertThat(equippedCardIds()).hasSize(5).contains(gained.getId()).doesNotContain(owned.getFirst().getId());

        DomainCard addedByHand = replaceCardByHand(gained);

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        assertThat(equippedCardIds()).hasSize(5).contains(addedByHand.getId()).doesNotContain(owned.getFirst().getId());
        assertThat(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(
                testSheet.getId(), owned.getFirst().getId())).isPresent();
    }

    @Test
    void undoLevelUp_WhenTheTradedSlotWasFilledByHand_ReturnsTheTradedCardToTheVault() throws Exception {
        List<DomainCard> owned = equipFiveCards();
        DomainCard tradedIn = saveDomainCard("Traded In");
        LevelUpRequest request = basicRequest();
        request.setTrades(List.of(DomainCardTradeRequest.builder()
                .tradeOutCardIds(List.of(owned.getFirst().getId()))
                .tradeInCardIds(List.of(tradedIn.getId()))
                .equipTradedInCardIds(List.of(tradedIn.getId())).build()));
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();

        DomainCard addedByHand = replaceCardByHand(tradedIn);

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        assertThat(equippedCardIds()).hasSize(5).contains(addedByHand.getId()).doesNotContain(owned.getFirst().getId());
        assertThat(characterSheetDomainCardRepository.findByCharacterSheetIdAndDomainCardId(
                testSheet.getId(), owned.getFirst().getId())).isPresent();
    }

    @Test
    void levelUpThenUndo_CardsThatLeftTheLoadout_AreSwitchedOffAndKeepTheirUses() throws Exception {
        List<DomainCard> owned = equipFiveCards();
        DomainCard vaulted = owned.get(0);
        DomainCard tradedOut = owned.get(1);
        DomainCard untouched = owned.get(2);
        for (DomainCard card : List.of(vaulted, tradedOut, untouched)) {
            switchOnWithOneUse(card);
        }
        flushAndClear();
        LevelUpRequest request = basicRequest();
        request.setUnequipDomainCardId(vaulted.getId());
        request.setTrades(List.of(DomainCardTradeRequest.builder()
                .tradeOutCardIds(List.of(tradedOut.getId()))
                .tradeInCardIds(List.of(saveDomainCard("Traded In").getId())).build()));

        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        assertThat(actionStateOf(vaulted)).isEqualTo("1 used, off");
        assertThat(actionStateOf(tradedOut)).isEqualTo("1 used, off");
        assertThat(actionStateOf(untouched)).isEqualTo("1 used, on");

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        assertThat(equippedCardIds()).contains(vaulted.getId(), tradedOut.getId());
        assertThat(actionStateOf(vaulted)).isEqualTo("1 used, off");
        assertThat(actionStateOf(tradedOut)).isEqualTo("1 used, off");
        assertThat(actionStateOf(untouched)).isEqualTo("1 used, on");
    }

    @Test
    void undoLevelUp_RemovesACardsOneTimeChoiceUntilTheCardIsTakenAgain() throws Exception {
        equipFiveCards();
        DomainCard gained = saveDomainCard("Gained");
        LevelUpRequest request = basicRequest();
        request.setNewDomainCardId(gained.getId());
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        saveOneTimeChoice(gained, "first");
        expectChosenOptions("first");

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();
        expectChosenOptions();

        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();
        expectChosenOptions("first");
    }

    @Test
    void undoLevelUp_WhenThePlayerSwitchedOnACardItRemoves_SwitchesItOff() throws Exception {
        equipFiveCards();
        DomainCard gained = saveDomainCard("Gained");
        LevelUpRequest request = basicRequest();
        request.setNewDomainCardId(gained.getId());
        postLevelUp(request).andExpect(status().isOk());
        switchOnWithOneUse(gained);
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk());
        flushAndClear();

        assertThat(actionStateOf(gained)).isEqualTo("1 used, off");
    }

    @Test
    void levelUp_NullExperienceId_Returns400() throws Exception {
        setLevelByHand(2);
        LevelUpRequest request = requestOf(AdvancementType.BOOST_EXPERIENCES, AdvancementType.GAIN_HP);
        request.getAdvancements().getFirst().setExperienceIds(java.util.Arrays.asList(null, 5L));

        postLevelUp(request).andExpect(status().isBadRequest());
    }

    @Test
    void levelUp_NullTradeCardIds_Return400() throws Exception {
        DomainCard owned = equipFiveCards().getFirst();
        List<Long> nullId = java.util.Collections.singletonList(null);
        for (DomainCardTradeRequest trade : java.util.Arrays.asList(
                DomainCardTradeRequest.builder().tradeOutCardIds(List.of(owned.getId())).tradeInCardIds(nullId).build(),
                DomainCardTradeRequest.builder().tradeOutCardIds(nullId).tradeInCardIds(List.of(owned.getId())).build(),
                null)) {
            LevelUpRequest request = basicRequest();
            request.setTrades(java.util.Collections.singletonList(trade));
            postLevelUp(request).andExpect(status().isBadRequest());
        }
    }

    @Test
    void levelUpThenUndo_EquippedFeatureCard_UsesTheRoomMadeByATrade() throws Exception {
        List<DomainCard> owned = equipFiveCards();
        DomainCard tradedIn = saveDomainCard("Traded In");
        DomainCard featureCard = saveDomainCard("Feature Card");
        LevelUpRequest request = featureCardRequest(featureCard);
        request.setTrades(List.of(DomainCardTradeRequest.builder()
                .tradeOutCardIds(List.of(owned.getFirst().getId()))
                .tradeInCardIds(List.of(tradedIn.getId())).build()));

        postLevelUp(request).andExpect(status().isOk());

        assertThat(characterAdvancementLogRepository.findByCharacterSheetId(testSheet.getId()).getFirst()
                .getAdvancementData()).contains("\"domainCardId\":" + featureCard.getId() + ",\"equipped\":true");
        entityManager.flush();
        entityManager.clear();
        assertThat(equippedCardIds()).hasSize(5).contains(featureCard.getId())
                .doesNotContain(tradedIn.getId(), owned.getFirst().getId());

        entityManager.clear();
        mockMvc.perform(delete("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk());
        entityManager.flush();
        entityManager.clear();
        assertThat(equippedCardIds())
                .containsExactlyInAnyOrderElementsOf(owned.stream().map(DomainCard::getId).toList());
        assertThat(characterSheetDomainCardRepository.findByCharacterSheetId(testSheet.getId())).hasSize(5);
    }

    @Test
    void levelUp_EquippedFeatureCardBeyondFiveActiveCards_Returns400() throws Exception {
        equipFiveCards();

        postLevelUp(featureCardRequest(saveDomainCard("Feature Card"))).andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions postLevelUp(LevelUpRequest request) throws Exception {
        return mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
                .cookie(new Cookie("AUTH_TOKEN", player1Token)));
    }

    private org.springframework.test.web.servlet.ResultActions undoLastLevelUp() throws Exception {
        return mockMvc.perform(delete("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                .cookie(new Cookie("AUTH_TOKEN", player1Token)));
    }

    private org.springframework.test.web.servlet.ResultActions getOptions() throws Exception {
        return mockMvc.perform(get("/api/dh/character-sheets/{id}/level-up-options", testSheet.getId())
                .cookie(new Cookie("AUTH_TOKEN", player1Token))).andExpect(status().isOk());
    }

    private void expectMulticlassRemaining(int remaining) throws Exception {
        getOptions().andExpect(jsonPath("$.availableAdvancements[?(@.type == 'MULTICLASS')].remaining").value(remaining));
        flushAndClear();
    }

    /** Expects the original domain plus one multiclass domain, and no further multiclass. */
    private void expectOnlyMulticlassDomain(Domain domain, int maxLevel) throws Exception {
        getOptions()
                .andExpect(jsonPath("$.domainAccess.length()").value(2))
                .andExpect(jsonPath("$.domainAccess[?(@.domainId == " + domain.getId() + ")].maxLevel").value(maxLevel));
        flushAndClear();
        expectMulticlassRemaining(0);
    }

    /** Writes pending changes and detaches everything, so the next request loads its data afresh. */
    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private void setLevelByHand(int level) {
        characterSheetRepository.findById(testSheet.getId()).orElseThrow().setLevel(level);
        flushAndClear();
    }

    private void removeSubclassCardByHand(SubclassCard card) {
        characterSheetRepository.findById(testSheet.getId()).orElseThrow()
                .getSubclassCards().removeIf(held -> held.getId().equals(card.getId()));
        flushAndClear();
    }

    private List<Long> heldSubclassCardIds() {
        return characterSheetRepository.findById(testSheet.getId()).orElseThrow()
                .getSubclassCards().stream().map(SubclassCard::getId).toList();
    }

    /** Swaps an owned card for a new equipped one, as a sheet edit would. */
    private DomainCard replaceCardByHand(DomainCard owned) {
        characterSheetDomainCardRepository.delete(characterSheetDomainCardRepository
                .findByCharacterSheetIdAndDomainCardId(testSheet.getId(), owned.getId()).orElseThrow());
        DomainCard added = saveDomainCard("Added By Hand");
        characterSheetDomainCardRepository.save(CharacterSheetDomainCard.builder()
                .characterSheet(characterSheetRepository.getReferenceById(testSheet.getId()))
                .domainCard(added).equipped(true).build());
        flushAndClear();
        return added;
    }

    private Domain saveDomain(String name) {
        return domainRepository.save(Domain.builder().name(name).expansion(testExpansion).isOfficial(true).build());
    }

    private Class saveClass(String name) {
        return classRepository.save(Class.builder().name(name).expansion(testExpansion)
                .startingEvasion(10).startingHitPoints(6).isOfficial(true).build());
    }

    private SubclassCard saveFoundation(String name, Class associatedClass, Domain... domains) {
        SubclassPath path = subclassPathRepository.save(SubclassPath.builder()
                .name(name).associatedClass(associatedClass).expansion(testExpansion)
                .associatedDomains(Set.of(domains)).build());
        return subclassCardRepository.save(SubclassCard.builder()
                .name(name + " Foundation").level(SubclassLevel.FOUNDATION)
                .subclassPath(path).expansion(testExpansion).isOfficial(true).build());
    }

    private LevelUpRequest multiclassRequest(SubclassCard foundation, Domain domain) {
        return LevelUpRequest.builder()
                .advancements(List.of(AdvancementChoice.builder().type(AdvancementType.MULTICLASS)
                        .subclassCardId(foundation.getId()).multiclassDomainId(domain.getId()).build()))
                .build();
    }

    private LevelUpRequest basicRequest() {
        return requestOf(AdvancementType.GAIN_HP, AdvancementType.GAIN_STRESS);
    }

    private LevelUpRequest requestOf(AdvancementType first, AdvancementType second) {
        return LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(first).build(),
                        AdvancementChoice.builder().type(second).build()))
                .build();
    }

    private LevelUpRequest featureCardRequest(DomainCard featureCard) {
        return LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build(),
                        AdvancementChoice.builder().type(AdvancementType.FEATURE_DOMAIN_CARD)
                                .domainCardId(featureCard.getId()).equipDomainCard(true).build()))
                .build();
    }

    private DomainCard saveDomainCard(String name) {
        return saveDomainCard(name, testDomain, 1);
    }

    private DomainCard saveDomainCard(String name, Domain domain, int level) {
        return domainCardRepository.save(DomainCard.builder()
                .name(name).associatedDomain(domain).level(level).recallCost(0)
                .type(DomainCardType.SPELL).expansion(testExpansion).isOfficial(true).build());
    }

    /** Moves the sheet to level 2 with five equipped cards, detached so requests load it afresh. */
    private List<DomainCard> equipFiveCards() {
        testSheet.setLevel(2);
        testSheet = characterSheetRepository.save(testSheet);
        List<DomainCard> cards = java.util.stream.IntStream.rangeClosed(1, 5)
                .mapToObj(i -> saveDomainCard("Owned " + i)).toList();
        cards.forEach(card -> characterSheetDomainCardRepository.save(CharacterSheetDomainCard.builder()
                .characterSheet(testSheet).domainCard(card).equipped(true).build()));
        entityManager.flush();
        entityManager.clear();
        return cards;
    }

    /** Gives the card a one-time choice with a single option, and saves that option for the sheet. */
    private void saveOneTimeChoice(DomainCard card, String option) throws Exception {
        Feature feature = Feature.builder()
                .name(card.getName()).featureType(FeatureType.DOMAIN).isOfficial(true).build();
        FeatureAction action = FeatureAction.builder()
                .feature(feature).displayOrder(0).actionType(FeatureActionType.ONE_TIME_CHOICE).build();
        action.getSteps().add(FeatureActionStep.builder().featureAction(action).displayOrder(0)
                .stepType(FeatureStepType.NARRATIVE).rendersChip(false).choiceOption(option).choicePicks(1).build());
        feature.getActions().add(action);
        entityManager.persist(feature);
        domainCardRepository.findById(card.getId()).orElseThrow().setFeatures(new HashSet<>(Set.of(feature)));
        flushAndClear();

        mockMvc.perform(put("/api/dh/character-sheets/{id}", testSheet.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"chosenOptions\": [\"%s\"]}]}"
                        .formatted(card.getId(), action.getId(), option))
                .cookie(new Cookie("AUTH_TOKEN", player1Token))).andExpect(status().isOk());
        flushAndClear();
    }

    private void expectChosenOptions(String... options) throws Exception {
        mockMvc.perform(get("/api/dh/character-sheets/{id}", testSheet.getId()).param("expand", "actions")
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(jsonPath("$.featureActionStates[*].chosenOptions[*]", equalTo(List.of(options))));
        flushAndClear();
    }

    /** Records one use of a new action on the card, and switches the action on. */
    private void switchOnWithOneUse(DomainCard card) {
        Feature feature = Feature.builder()
                .name(card.getName()).featureType(FeatureType.DOMAIN).isOfficial(true).build();
        entityManager.persist(feature);
        FeatureAction action = FeatureAction.builder()
                .feature(feature).displayOrder(0).actionType(FeatureActionType.TOGGLE).usesMax(1).build();
        entityManager.persist(action);
        entityManager.persist(CharacterSheetActionState.builder()
                .characterSheet(characterSheetRepository.getReferenceById(testSheet.getId()))
                .card(domainCardRepository.getReferenceById(card.getId()))
                .featureAction(action).used(1).active(true).build());
    }

    private String actionStateOf(DomainCard card) {
        CharacterSheetActionState state = entityManager.createQuery(
                        "SELECT s FROM CharacterSheetActionState s WHERE s.card.id = :cardId", CharacterSheetActionState.class)
                .setParameter("cardId", card.getId()).getSingleResult();
        return state.getUsed() + " used, " + (state.getActive() ? "on" : "off");
    }

    private List<Long> equippedCardIds() {
        return characterSheetDomainCardRepository.findByCharacterSheetId(testSheet.getId()).stream()
                .filter(CharacterSheetDomainCard::getEquipped)
                .map(card -> card.getDomainCard().getId()).toList();
    }

    // ==================== UNDO LEVEL-UP TESTS ====================

    @Test
    void undoLevelUp_SucceedsAndReturnsSheetAtPreviousLevel() throws Exception {
        // First do a level up
        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Test experience")
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk());

        // Now undo
        mockMvc.perform(delete("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(1));
    }

    @Test
    void undoLevelUp_WithNoHistory_Returns400() throws Exception {
        mockMvc.perform(delete("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isBadRequest());
    }

    /**
     * Exercises the two companion-reversal failure modes a Mockito-only test cannot catch
     * (WP5's round-trip tests all stub {@code companionRepository.save} and never touch a real
     * database): that {@code companion.getTrainings()}/{@code getExperiences()}
     * {@code removeIf(...)} actually deletes the child row via {@code orphanRemoval} rather than
     * merely orphaning it, and that the tier-transition companion Experience grant satisfies the
     * {@code chk_experience_single_owner} CHECK constraint (companion set, characterSheet null).
     */
    @Test
    void levelUpThenUndo_CompanionTrainingAndExperience_RoundTripsThroughRealDatabase() throws Exception {
        Companion companion = createCompanion("Rufus", testSheet);
        // A Training pick is only available to a character with the Companion feature itself
        // (core-01:1249) -- see the rules-fidelity gate in LevelUpService.hasCompanionFeature.
        grantCompanionFeature(testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Survived the dragon attack")
                .companionTrainings(List.of(CompanionTrainingChoice.builder()
                        .companionId(companion.getId()).option(CompanionTrainingOption.AWARE).build()))
                .companionExperiences(List.of(CompanionExperienceGrant.builder()
                        .companionId(companion.getId()).description("Loyal tracker").build()))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(2));

        Companion afterLevelUp = companionRepository.findById(companion.getId()).orElseThrow();
        assertThat(afterLevelUp.getTrainings()).hasSize(1);
        assertThat(afterLevelUp.getExperiences()).hasSize(1);
        Experience grantedExp = afterLevelUp.getExperiences().iterator().next();
        assertThat(grantedExp.getCharacterSheet()).isNull();
        assertThat(grantedExp.getCompanion().getId()).isEqualTo(companion.getId());
        Long trainingId = afterLevelUp.getTrainings().iterator().next().getId();
        Long experienceId = grantedExp.getId();

        mockMvc.perform(delete("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.level").value(1));

        Companion afterUndo = companionRepository.findById(companion.getId()).orElseThrow();
        assertThat(afterUndo.getTrainings()).isEmpty();
        assertThat(afterUndo.getExperiences()).isEmpty();

        // Prove the rows are actually gone from the database, not just dropped from the
        // in-memory collection.
        assertThat(companionTrainingRepository.findById(trainingId)).isEmpty();
        assertThat(experienceRepository.findById(experienceId)).isEmpty();
    }

    /**
     * The INTELLIGENT training needs one of the companion's Experiences as its target, and the
     * options response is the only place the level-up page can read them from. The target chosen
     * here is therefore taken from that response rather than from the database.
     */
    @Test
    void levelUpThenUndo_IntelligentTraining_TargetsAnExperienceListedInTheOptions() throws Exception {
        Companion companion = createCompanion("Rufus", testSheet);
        grantCompanionFeature(testSheet);
        Long trackerId = saveCompanionExperience(companion, "Loyal tracker").getId();
        Long swimmerId = saveCompanionExperience(companion, "Strong swimmer").getId();
        setLevelByHand(2);

        String options = getOptions()
                .andExpect(jsonPath("$.companionTraining.length()").value(1))
                .andExpect(jsonPath("$.companionTraining[0].currentStats.experiences.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        flushAndClear();
        List<Integer> listedIds = com.jayway.jsonpath.JsonPath.read(options,
                "$.companionTraining[0].currentStats.experiences[?(@.description == 'Loyal tracker' && @.modifier == 2)].id");
        assertThat(listedIds).containsExactly(trackerId.intValue());

        LevelUpRequest request = basicRequest();
        request.setCompanionTrainings(List.of(CompanionTrainingChoice.builder()
                .companionId(companion.getId()).option(CompanionTrainingOption.INTELLIGENT)
                .targetExperienceId(listedIds.getFirst().longValue()).build()));
        postLevelUp(request).andExpect(status().isOk());
        flushAndClear();

        assertThat(experienceRepository.findById(trackerId).orElseThrow().getModifier()).isEqualTo(3);
        assertThat(experienceRepository.findById(swimmerId).orElseThrow().getModifier()).isEqualTo(2);
        assertThat(companionRepository.findById(companion.getId()).orElseThrow().getTrainings())
                .singleElement()
                .satisfies(training -> {
                    assertThat(training.getOption()).isEqualTo(CompanionTrainingOption.INTELLIGENT);
                    assertThat(training.getTargetExperience().getId()).isEqualTo(trackerId);
                });
        flushAndClear();

        undoLastLevelUp().andExpect(status().isOk()).andExpect(jsonPath("$.level").value(2));
        flushAndClear();

        assertThat(experienceRepository.findById(trackerId).orElseThrow().getModifier()).isEqualTo(2);
        assertThat(experienceRepository.findById(swimmerId).orElseThrow().getModifier()).isEqualTo(2);
        assertThat(companionRepository.findById(companion.getId()).orElseThrow().getTrainings()).isEmpty();
    }

    /**
     * Rules-fidelity regression: the right to a companion Training pick comes from the
     * Companion feature itself (core-01:1249), not from merely owning an active companion.
     * {@code testSheet} here is the plain Pyromancer Wizard from {@code setUp()} -- no Companion
     * feature -- with a GM-granted companion attached; the level-up must succeed with zero
     * companion Training picks in the payload rather than demanding one. Uses a non-tier
     * transition (2 -&gt; 3) to isolate the Training gate; see the sibling test below for the
     * tier-transition Experience-grant gate, which is scoped by the same Companion-feature
     * condition.
     */
    @Test
    void levelUp_NonBeastboundCharacterWithGmGrantedCompanion_SucceedsWithNoTrainingPayload() throws Exception {
        createCompanion("Whiskers", testSheet);
        testSheet.setLevel(2);
        testSheet = characterSheetRepository.save(testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(3));
    }

    /**
     * The case that actually mattered: a tier transition (1 -&gt; 2, {@code testSheet}'s default
     * starting level) used to force exactly one companion Experience grant regardless of class.
     * "Whenever you gain a new Experience, your companion also gains one" (core-01:1319) is a
     * Ranger Companion sheet build step, gated by the same Companion feature as the Training
     * pick -- a Wizard's GM-granted companion gets neither, and the level-up must succeed with
     * no companion Experience in the payload.
     */
    @Test
    void levelUp_NonBeastboundCharacterWithGmGrantedCompanion_TierTransitionSucceedsWithNoExperiencePayload() throws Exception {
        createCompanion("Whiskers", testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Survived the dragon attack")
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(2));
    }

    /**
     * Submitting a companion Experience grant anyway, for a companion on a character without the
     * Companion feature, must be rejected rather than silently accepted or silently ignored.
     */
    @Test
    void levelUp_NonBeastboundCharacterWithGmGrantedCompanion_SubmittingExperienceGrantAnywayReturns400() throws Exception {
        Companion companion = createCompanion("Whiskers", testSheet);

        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Survived the dragon attack")
                .companionExperiences(List.of(CompanionExperienceGrant.builder()
                        .companionId(companion.getId()).description("Loyal pet").build()))
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isBadRequest());
    }

    // ==================== BOOST NEW EXPERIENCE TESTS ====================

    @Test
    void levelUp_TierTransition_BoostNewExperience_BothExperiencesBoosted() throws Exception {
        // Create an existing experience for the character via the sheet's collection
        Experience existingExp = Experience.builder()
                .characterSheet(testSheet)
                .createdBy(player1)
                .description("Existing battle experience")
                .modifier(2)
                .build();
        testSheet.getExperiences().add(existingExp);
        testSheet = characterSheetRepository.save(testSheet);
        final Experience savedExistingExp = testSheet.getExperiences().stream()
                .filter(e -> "Existing battle experience".equals(e.getDescription()))
                .findFirst().orElseThrow();

        // Level up at tier boundary (1->2) with boostNewExperience=true
        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder()
                                .type(AdvancementType.BOOST_EXPERIENCES)
                                .experienceIds(List.of(savedExistingExp.getId()))
                                .boostNewExperience(true)
                                .build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build()
                ))
                .newExperienceDescription("Survived the dragon attack")
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player1Token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.characterSheet.level").value(2))
                .andExpect(jsonPath("$.advancementLogId").isNumber())
                .andExpect(jsonPath("$.appliedChanges").isArray());

        // Verify existing experience was boosted from 2 to 3
        Experience updatedExisting = experienceRepository.findById(savedExistingExp.getId()).orElseThrow();
        assertThat(updatedExisting.getModifier()).isEqualTo(3);

        // Verify new tier experience was created with modifier 3 (2 base + 1 boost)
        List<Experience> allExperiences = experienceRepository.findByCharacterSheetId(testSheet.getId());
        var newTierExps = allExperiences.stream()
                .filter(e -> !e.getId().equals(savedExistingExp.getId()))
                .toList();
        assertThat(newTierExps).hasSize(1);
        assertThat(newTierExps.get(0).getModifier()).isEqualTo(3);
        assertThat(newTierExps.get(0).getDescription()).isEqualTo("Survived the dragon attack");
    }

    // ==================== ACCESS CONTROL TESTS ====================

    @Test
    void levelUp_AsNonOwnerNonModerator_Returns403() throws Exception {
        LevelUpRequest request = LevelUpRequest.builder()
                .advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build()
                ))
                .newExperienceDescription("Test")
                .build();

        mockMvc.perform(post("/api/dh/character-sheets/{id}/level-up", testSheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .cookie(new Cookie("AUTH_TOKEN", player2Token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void getLevelUpOptions_Unauthenticated_Returns401() throws Exception {
        mockMvc.perform(get("/api/dh/character-sheets/{id}/level-up-options", testSheet.getId()))
                .andExpect(status().isUnauthorized());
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

    private CharacterSheet createCharacterSheet(String name, String pronouns, Integer level, User owner) {
        CharacterSheet sheet = CharacterSheet.builder()
                .name(name)
                .pronouns(pronouns)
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
                .hitPointMax(10).hitPointMarked(0)
                .stressMax(6).stressMarked(0)
                .hopeMax(3).hopeMarked(0)
                .gold(50)
                .owner(owner)
                .build();
        return characterSheetRepository.save(sheet);
    }

    /**
     * Grants the Companion feature (core-01:1249, Beastbound's foundation feature) to a
     * character sheet by attaching a Feature named "Companion" (type {@code SUBCLASS}) to a new
     * subclass card and adding that card to the sheet -- the only thing
     * {@code LevelUpService.hasCompanionFeature} actually checks for, independent of any
     * specific class/path.
     */
    private void grantCompanionFeature(CharacterSheet characterSheet) {
        Feature companionFeature = featureRepository.save(Feature.builder()
                .name("Companion")
                .featureType(FeatureType.SUBCLASS)
                .expansion(testExpansion)
                .isOfficial(true)
                .build());
        SubclassCard companionCard = subclassCardRepository.save(SubclassCard.builder()
                .name("Beastbound Foundation")
                .level(SubclassLevel.SPECIALIZATION)
                .subclassPath(testPath)
                .expansion(testExpansion)
                .isOfficial(true)
                .features(Set.of(companionFeature))
                .build());
        characterSheet.getSubclassCards().add(companionCard);
        characterSheetRepository.save(characterSheet);
    }

    private Companion createCompanion(String name, CharacterSheet characterSheet) {
        Companion companion = Companion.builder()
                .characterSheet(characterSheet)
                .name(name)
                .attackName("Bite")
                .baseAttackRange(Range.CLOSE)
                .baseDamageDice(DiceType.D6)
                .baseEvasion(10)
                .baseStressMax(3)
                .stressMarked(0)
                .origin(CompanionOrigin.SUBCLASS_FEATURE)
                .advancesOnLevelUp(true)
                .build();
        return companionRepository.save(companion);
    }

    private Experience saveCompanionExperience(Companion companion, String description) {
        return experienceRepository.save(Experience.builder()
                .companion(companion).createdBy(player1).description(description).modifier(2).build());
    }
}
