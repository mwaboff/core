package com.aboff.core.service.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.AdvancementChoice;
import com.aboff.core.model.dto.dh.request.CompanionExperienceGrant;
import com.aboff.core.model.dto.dh.request.CompanionTrainingChoice;
import com.aboff.core.model.dto.dh.request.DomainCardTradeRequest;
import com.aboff.core.model.dto.dh.request.LevelUpRequest;
import com.aboff.core.model.dto.dh.response.*;
import com.aboff.core.model.entity.dh.*;
import com.aboff.core.model.enums.AdvancementType;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.CompanionOrigin;
import com.aboff.core.model.enums.CompanionTrainingOption;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.SubclassLevel;
import com.aboff.core.model.enums.Trait;
import com.aboff.core.model.enums.ViciousAxis;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.*;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Service for managing character level-up operations in the Daggerheart TTRPG system.
 * <p>
 * Handles the complex level-up workflow including advancement selection, tier transitions,
 * domain card management, and undo support via advancement logs.
 * </p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LevelUpService {

    private static final int MAX_LEVEL = 10;
    private static final int MAX_EQUIPPED_DOMAIN_CARDS = 5;

    /** Name of the Brawler class feature that grants the Combo Die. */
    private static final String COMBO_STRIKE_FEATURE_NAME = "Combo Strike";

    /** Name of the Beastbound foundation feature that grants a companion. */
    private static final String COMPANION_FEATURE_NAME = "Companion";

    /** Name of the Beastbound specialization feature granting one extra companion Training pick. */
    private static final String EXPERT_TRAINING_FEATURE_NAME = "Expert Training";

    /** Name of the Beastbound mastery feature granting two extra companion Training picks. */
    private static final String ADVANCED_TRAINING_FEATURE_NAME = "Advanced Training";

    private final CharacterSheetRepository characterSheetRepository;
    private final CharacterSheetDomainCardRepository characterSheetDomainCardRepository;
    private final CharacterAdvancementLogRepository characterAdvancementLogRepository;
    private final ExperienceRepository experienceRepository;
    private final DomainCardRepository domainCardRepository;
    private final SubclassCardRepository subclassCardRepository;
    private final SubclassPathRepository subclassPathRepository;
    private final CompanionRepository companionRepository;
    private final CompanionService companionService;
    private final UserRepository userRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final CharacterSheetService characterSheetService;
    private final CharacterSheetCardStateService cardStateService;
    private final AuditLogger auditLogger;
    private final ObjectMapper objectMapper;

    /**
     * Retrieves the available level-up options for a character sheet.
     *
     * @param characterSheetId the character sheet ID
     * @param auth the authentication object containing the current user
     * @return LevelUpOptionsResponse with available advancements and constraints
     * @throws EntityNotFoundException if the character sheet is not found
     * @throws IllegalStateException if the character is at max level
     */
    @Transactional(readOnly = true)
    public LevelUpOptionsResponse getLevelUpOptions(Long characterSheetId, Authentication auth) {
        CharacterSheet sheet = characterSheetRepository.findActiveById(characterSheetId)
                .orElseThrow(() -> new EntityNotFoundException("CharacterSheet not found with id: " + characterSheetId));

        characterSheetService.validateAccess(sheet, auth, "view level-up options");

        int currentLevel = sheet.getLevel();
        if (currentLevel >= MAX_LEVEL) {
            throw new IllegalStateException("Character is already at maximum level " + MAX_LEVEL);
        }

        int nextLevel = currentLevel + 1;
        int currentTier = getTierForLevel(currentLevel);
        int nextTier = getTierForLevel(nextLevel);
        boolean isTierTransition = nextTier > currentTier;

        List<CharacterAdvancementLog> logs =
                characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(characterSheetId);
        AdvancementHistory history = AdvancementHistory.from(logs, currentLevel, objectMapper);
        List<DomainAccess.Multiclass> multiclasses = multiclassesOf(logs, sheet);
        AdvancementSlots slots = new AdvancementSlots(history, nextTier, !multiclasses.isEmpty());

        List<AvailableAdvancement> availableAdvancements = buildAvailableAdvancements(sheet, nextTier, slots);
        SortedMap<Long, Integer> maxCardLevelByDomainId =
                DomainAccess.of(sheet.getSubclassCards(), multiclasses, nextLevel).maxLevelByDomainId();
        List<Integer> extraCardCaps = openExtraCardCaps(history, slots, nextLevel);

        long equippedCount = characterSheetDomainCardRepository.countEquippedByCharacterSheetId(characterSheetId);

        List<Companion> eligibleCompanions = getEligibleCompanions(sheet);
        // Only a character with the Companion feature itself (Beastbound's foundation feature,
        // core-01:1249) gets a Training-pick step -- a GM-granted companion on, say, a Wizard
        // does not, regardless of advancesOnLevelUp.
        List<CompanionLevelUpOptionsResponse> companionTraining = hasCompanionFeature(sheet)
                ? eligibleCompanions.stream().map(companion -> toCompanionLevelUpOption(companion, 1)).toList()
                : List.of();

        List<Companion> restorableCompanions = companionRepository.findByCharacterSheetId(characterSheetId).stream()
                .filter(Companion::isDeleted)
                .filter(companion -> companion.getOrigin() == CompanionOrigin.SUBCLASS_FEATURE)
                .toList();

        log.debug("Retrieved level-up options for character sheet {} (level {} -> {})", characterSheetId, currentLevel, nextLevel);

        return LevelUpOptionsResponse.builder()
                .currentLevel(currentLevel)
                .nextLevel(nextLevel)
                .currentTier(currentTier)
                .nextTier(nextTier)
                .isTierTransition(isTierTransition)
                .availableAdvancements(availableAdvancements)
                .domainCardLevelCap(nextLevel)
                .gainDomainCardLevelCap(extraCardCaps.isEmpty() ? null : extraCardCaps.getFirst())
                .gainDomainCardLevelCaps(extraCardCaps)
                .accessibleDomainIds(maxCardLevelByDomainId.keySet())
                .domainAccess(maxCardLevelByDomainId.entrySet().stream()
                        .map(entry -> new DomainAccessResponse(entry.getKey(), entry.getValue()))
                        .toList())
                .equippedDomainCardCount(equippedCount)
                .maxEquippedDomainCards(MAX_EQUIPPED_DOMAIN_CARDS)
                .companionTraining(companionTraining)
                .restorableCompanions(restorableCompanions.stream()
                        .map(companion -> companionService.toResponse(companion, Set.of()))
                        .toList())
                .build();
    }

    /**
     * Performs a level-up operation on a character sheet.
     *
     * @param characterSheetId the character sheet ID
     * @param request the level-up request containing advancement choices
     * @param auth the authentication object containing the current user
     * @return LevelUpResponse with the updated character sheet and applied changes
     * @throws EntityNotFoundException if the character sheet or referenced entities are not found
     * @throws IllegalStateException if validation fails or the character is at max level
     */
    @Transactional
    public LevelUpResponse levelUp(Long characterSheetId, LevelUpRequest request, Authentication auth) {
        CharacterSheet sheet = characterSheetRepository.findActiveByIdForUpdate(characterSheetId)
                .orElseThrow(() -> new EntityNotFoundException("CharacterSheet not found with id: " + characterSheetId));

        characterSheetService.validateAccess(sheet, auth, "level up");

        int currentLevel = sheet.getLevel();
        if (currentLevel >= MAX_LEVEL) {
            throw new IllegalStateException("Character is already at maximum level " + MAX_LEVEL);
        }

        int nextLevel = currentLevel + 1;
        int currentTier = getTierForLevel(currentLevel);
        int nextTier = getTierForLevel(nextLevel);
        boolean isTierTransition = nextTier > currentTier;

        List<CharacterAdvancementLog> logs =
                characterAdvancementLogRepository.findByCharacterSheetIdOrderByToLevelAscIdAsc(characterSheetId);
        AdvancementHistory history = AdvancementHistory.from(logs, currentLevel, objectMapper);
        List<DomainAccess.Multiclass> multiclasses = multiclassesOf(logs, sheet);
        AdvancementSlots slots = new AdvancementSlots(history, nextTier, !multiclasses.isEmpty());

        // Snapshot eligible companions BEFORE any mutation -- this single snapshot is what gives
        // a companion created or restored later in this same call no Training pick and no
        // Experience grant this level-up (plan section 3.1).
        List<Companion> eligibleCompanions = getEligibleCompanions(sheet);

        // Validate request
        validateLevelUpRequest(request, sheet, nextTier, history, slots, multiclasses, isTierTransition, nextLevel, eligibleCompanions);

        List<String> appliedChanges = new ArrayList<>();
        Map<String, Object> advancementDataMap = new LinkedHashMap<>();

        // Snapshot previous values
        Map<String, Object> previousValues = snapshotPreviousValues(sheet, request, eligibleCompanions);
        advancementDataMap.put("previousValues", previousValues);

        // Step 1 - Tier Achievements
        Map<String, Object> tierAchievements = new LinkedHashMap<>();
        if (isTierTransition) {
            applyTierAchievements(sheet, request, nextLevel, tierAchievements, appliedChanges, auth);
        }
        if (!tierAchievements.isEmpty()) {
            advancementDataMap.put("tierAchievements", tierAchievements);
        }

        // Step 1.5 - Companion Experience grants (tier transitions only)
        if (isTierTransition) {
            // Both the forced Training pick and the forced Experience grant flow from the same
            // source -- Beastbound's Companion feature (core-01:1249) is what puts a character's
            // hands on the Ranger Companion sheet in the first place, and "whenever you gain a
            // new Experience, your companion also gains one" (core-01:1319) is a build step on
            // that sheet. A companionsEnabled flag with no Companion feature (a GM-granted pet on
            // any other class) gets neither -- see companionExperienceEligibleCompanions(sheet).
            List<Companion> companionExperienceEligible = companionExperienceEligibleCompanions(sheet, eligibleCompanions);
            List<Map<String, Object>> companionExperiencesLog =
                    applyCompanionExperienceGrants(request, companionExperienceEligible, appliedChanges, auth);
            if (!companionExperiencesLog.isEmpty()) {
                advancementDataMap.put("companionExperiences", companionExperiencesLog);
            }
        }

        // Step 2 - Apply advancements in list order
        Long newTierExpId = tierAchievements.containsKey("experienceCreatedId") ?
                toLong(tierAchievements.get("experienceCreatedId")) : null;
        List<Map<String, Object>> advancementsList = new ArrayList<>();
        for (AdvancementChoice choice : request.getAdvancements()) {
            Map<String, Object> advData = applyAdvancement(sheet, choice, appliedChanges, newTierExpId);
            advancementsList.add(advData);
        }
        advancementDataMap.put("advancements", advancementsList);

        // Step 2.5 - Companion creation/restoration (multiclassing into a Companion-granting subclass)
        if (request.getNewCompanionId() != null) {
            Map<String, Object> companionCreatedLog =
                    applyCompanionCreationOrRestore(sheet, request, appliedChanges);
            advancementDataMap.put("companionCreated", companionCreatedLog);
        }

        // Step 2.6 - Companion Training picks
        if (request.getCompanionTrainings() != null && !request.getCompanionTrainings().isEmpty()) {
            List<Map<String, Object>> companionTrainingsLog =
                    applyCompanionTrainings(request.getCompanionTrainings(), eligibleCompanions, nextLevel, appliedChanges);
            advancementDataMap.put("companionTrainings", companionTrainingsLog);
        }

        // Step 3 - Damage Thresholds
        int prevMajor = sheet.getMajorDamageThreshold();
        int prevSevere = sheet.getSevereDamageThreshold();
        sheet.setMajorDamageThreshold(prevMajor + 1);
        sheet.setSevereDamageThreshold(prevSevere + 1);
        advancementDataMap.put("previousDamageThresholds", Map.of("major", prevMajor, "severe", prevSevere));
        appliedChanges.add("+1 to major and severe damage thresholds");

        // Step 4 - Domain Card
        if (request.getNewDomainCardId() != null) {
            DomainCard newCard = domainCardRepository.findById(request.getNewDomainCardId())
                    .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + request.getNewDomainCardId()));

            boolean equip = Boolean.TRUE.equals(request.getEquipNewDomainCard());
            CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                    .characterSheet(sheet)
                    .domainCard(newCard)
                    .equipped(equip)
                    .build();
            characterSheetDomainCardRepository.save(csdc);

            Map<String, Object> newDomainCardData = new LinkedHashMap<>();
            newDomainCardData.put("domainCardId", newCard.getId());
            newDomainCardData.put("equipped", equip);
            advancementDataMap.put("newDomainCard", newDomainCardData);
            appliedChanges.add("Added domain card '" + newCard.getName() + "'");
        }

        if (request.getUnequipDomainCardId() != null) {
            CharacterSheetDomainCard toUnequip = characterSheetDomainCardRepository
                    .findByCharacterSheetIdAndDomainCardId(characterSheetId, request.getUnequipDomainCardId())
                    .orElseThrow(() -> new EntityNotFoundException("Domain card association not found for unequip"));
            // Logged only when the card really was equipped, because undo re-equips the logged card.
            if (Boolean.TRUE.equals(toUnequip.getEquipped())) {
                toUnequip.setEquipped(false);
                characterSheetDomainCardRepository.save(toUnequip);
                advancementDataMap.put("unequipDomainCardId", request.getUnequipDomainCardId());
                appliedChanges.add("Unequipped domain card ID " + request.getUnequipDomainCardId());
            }
        }

        // Process Trades
        if (request.getTrades() != null && !request.getTrades().isEmpty()) {
            List<Map<String, Object>> tradesData = processTrades(sheet, request.getTrades(), appliedChanges);
            advancementDataMap.put("trades", tradesData);
        }

        // Increment level
        sheet.setLevel(nextLevel);
        appliedChanges.add("Level up to " + nextLevel);

        // Validate equipped count once every card has been added, unequipped or traded, so that
        // room made anywhere in the request counts. Throwing rolls the whole level-up back.
        long equippedCount = characterSheetDomainCardRepository.countEquippedByCharacterSheetId(characterSheetId);
        if (equippedCount > MAX_EQUIPPED_DOMAIN_CARDS) {
            throw new IllegalStateException("Equipped domain card count (" + equippedCount + ") exceeds maximum of " + MAX_EQUIPPED_DOMAIN_CARDS);
        }

        // Save character sheet
        CharacterSheet savedSheet = characterSheetRepository.save(sheet);
        cardStateService.switchOffOutsideLoadout(characterSheetId);

        // Save advancement log
        String advancementDataJson;
        try {
            advancementDataJson = objectMapper.writeValueAsString(advancementDataMap);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize advancement data", e);
        }

        CharacterAdvancementLog logEntry = CharacterAdvancementLog.builder()
                .characterSheet(savedSheet)
                .fromLevel(currentLevel)
                .toLevel(nextLevel)
                .tier(nextTier)
                .advancementData(advancementDataJson)
                .build();
        CharacterAdvancementLog savedLog = characterAdvancementLogRepository.save(logEntry);

        String advancementSummary = request.getAdvancements().stream()
                .map(a -> a.getType().name())
                .collect(Collectors.joining(", "));
        AuditContext levelUpCtx = AuditContext.forUser(auth).withCharacterSheetId(characterSheetId).build();
        auditLogger.log(AuditAction.CHARACTER_LEVELED_UP, levelUpCtx,
                String.format("level %d → %d, tier %d, advancements: %s", currentLevel, nextLevel, nextTier, advancementSummary));

        return LevelUpResponse.builder()
                .characterSheet(characterSheetService.toResponse(savedSheet, Set.of()))
                .advancementLogId(savedLog.getId())
                .appliedChanges(appliedChanges)
                .build();
    }

    /**
     * Undoes the level-up that brought a character to its current level.
     *
     * @param characterSheetId the character sheet ID
     * @param auth the authentication object containing the current user
     * @return CharacterSheetResponse with the character restored to their previous level
     * @throws EntityNotFoundException if the character sheet is not found
     * @throws IllegalStateException if no level-up to the current level is recorded
     */
    @Transactional
    @SuppressWarnings("unchecked")
    public CharacterSheetResponse undoLevelUp(Long characterSheetId, Authentication auth) {
        CharacterSheet sheet = characterSheetRepository.findActiveByIdForUpdate(characterSheetId)
                .orElseThrow(() -> new EntityNotFoundException("CharacterSheet not found with id: " + characterSheetId));

        characterSheetService.validateAccess(sheet, auth, "undo level-up");

        // The newest log for the current level describes how the character got here. Any older ones
        // were replaced after the level was lowered by hand.
        List<CharacterAdvancementLog> currentLevelLogs = characterAdvancementLogRepository
                .findByCharacterSheetIdAndToLevelOrderByIdDesc(characterSheetId, sheet.getLevel());
        if (currentLevelLogs.isEmpty()) {
            throw new IllegalStateException("No level-up history found for level " + sheet.getLevel());
        }
        CharacterAdvancementLog logEntry = currentLevelLogs.getFirst();

        Map<String, Object> data;
        try {
            data = objectMapper.readValue(logEntry.getAdvancementData(), Map.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize advancement data", e);
        }

        // Decrement level
        sheet.setLevel(logEntry.getFromLevel());

        // Restore damage thresholds
        Map<String, Object> prevThresholds = (Map<String, Object>) data.get("previousDamageThresholds");
        if (prevThresholds != null) {
            sheet.setMajorDamageThreshold(toInt(prevThresholds.get("major")));
            sheet.setSevereDamageThreshold(toInt(prevThresholds.get("severe")));
        }

        // Cards to equip again once everything else is reversed, as far as there is room
        List<Long> cardIdsToEquip = new ArrayList<>();

        // Reverse trades
        List<Map<String, Object>> tradesData = (List<Map<String, Object>>) data.get("trades");
        if (tradesData != null) {
            for (Map<String, Object> trade : tradesData) {
                List<Number> inIds = (List<Number>) trade.get("inIds");
                List<Number> outIds = (List<Number>) trade.get("outIds");
                List<Number> outEquipped = (List<Number>) trade.get("outEquipped");

                // Remove traded-in cards from collection (orphanRemoval handles DB delete)
                if (inIds != null) {
                    for (Number inId : inIds) {
                        sheet.getCharacterSheetDomainCards()
                                .removeIf(csdc -> csdc.getDomainCard().getId().equals(inId.longValue()));
                    }
                }

                // Re-add traded-out cards
                if (outIds != null) {
                    Set<Long> outEquippedSet = outEquipped != null ?
                            outEquipped.stream().map(Number::longValue).collect(Collectors.toSet()) :
                            Set.of();
                    for (Number outId : outIds) {
                        boolean alreadyHeld = sheet.getCharacterSheetDomainCards().stream()
                                .anyMatch(csdc -> csdc.getDomainCard().getId().equals(outId.longValue()));
                        if (alreadyHeld) {
                            continue; // The player added it back by hand; leave it as they put it.
                        }
                        DomainCard card = domainCardRepository.findById(outId.longValue())
                                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found for undo trade"));
                        CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                                .characterSheet(sheet)
                                .domainCard(card)
                                .equipped(false)
                                .build();
                        sheet.getCharacterSheetDomainCards().add(csdc);
                        if (outEquippedSet.contains(outId.longValue())) {
                            cardIdsToEquip.add(outId.longValue());
                        }
                    }
                }
            }
        }

        // Remove Step 4 domain card from collection (orphanRemoval handles DB delete)
        Map<String, Object> newDomainCard = (Map<String, Object>) data.get("newDomainCard");
        if (newDomainCard != null) {
            Long domainCardId = toLong(newDomainCard.get("domainCardId"));
            sheet.getCharacterSheetDomainCards()
                    .removeIf(csdc -> csdc.getDomainCard().getId().equals(domainCardId));
        }

        Long unequippedCardId = toLong(data.get("unequipDomainCardId"));
        if (unequippedCardId != null) {
            cardIdsToEquip.add(unequippedCardId);
        }

        // Reverse advancements
        Map<String, Object> previousValues = (Map<String, Object>) data.get("previousValues");
        List<Map<String, Object>> advancements = (List<Map<String, Object>>) data.get("advancements");
        if (advancements != null) {
            for (Map<String, Object> adv : advancements) {
                reverseAdvancement(sheet, adv, previousValues);
            }
        }

        equipWhileRoom(sheet, cardIdsToEquip);

        // Reverse tier achievements
        Map<String, Object> tierAchievements = (Map<String, Object>) data.get("tierAchievements");
        if (tierAchievements != null) {
            reverseTierAchievements(sheet, tierAchievements);
        }

        // Reverse companion state -- its own top-level step, not folded into reverseAdvancement's
        // switch (which has no default case and would silently no-op an unhandled entry).
        reverseCompanionChanges(sheet, data, previousValues);

        CharacterSheet savedSheet = characterSheetRepository.save(sheet);
        cardStateService.switchOffOutsideLoadout(characterSheetId);
        characterAdvancementLogRepository.deleteAll(logsToDeleteOnUndo(currentLevelLogs, savedSheet));

        AuditContext undoCtx = AuditContext.forUser(auth).withCharacterSheetId(characterSheetId).build();
        auditLogger.log(AuditAction.CHARACTER_LEVEL_UNDONE, undoCtx,
                String.format("level %d → %d", logEntry.getToLevel(), logEntry.getFromLevel()));

        return characterSheetService.toResponse(savedSheet, Set.of());
    }

    // ==================== HELPER METHODS ====================

    /**
     * Determines the tier for a given character level.
     *
     * @param level the character level (1-10)
     * @return the tier (1-4)
     */
    int getTierForLevel(int level) {
        if (level <= 1) return 1;
        if (level <= 4) return 2;
        if (level <= 7) return 3;
        return 4;
    }

    /**
     * Lists the multiclasses a character has: one per class gained that way and still held.
     */
    private List<DomainAccess.Multiclass> multiclassesOf(List<CharacterAdvancementLog> logs, CharacterSheet sheet) {
        return latestMulticlassByClassId(logs, sheet).entrySet().stream()
                .map(entry -> new DomainAccess.Multiclass(entry.getKey(), entry.getValue().multiclassDomainId()))
                .toList();
    }

    /**
     * Finds the latest multiclass entry of each class the character still holds a card of.
     * <p>
     * Unlike slot counting, this reads logs for every level: lowering the level by hand does not
     * turn a class gained by multiclassing into an original one.
     * </p>
     */
    private Map<Long, AdvancementHistory.Pick> latestMulticlassByClassId(List<CharacterAdvancementLog> logs,
                                                                         CharacterSheet sheet) {
        List<AdvancementHistory.Pick> picks = AdvancementHistory.fromAll(logs, objectMapper)
                .ofType(AdvancementType.MULTICLASS).stream()
                .sorted(Comparator.comparing(AdvancementHistory.Pick::logId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        Map<Long, Long> classIdByCardId = classIdsByCardId(
                picks.stream().map(AdvancementHistory.Pick::subclassCardId).toList(), sheet);
        Set<Long> heldClassIds = sheet.getSubclassCards().stream()
                .map(DomainAccess::classIdOf)
                .collect(Collectors.toSet());

        Map<Long, AdvancementHistory.Pick> latestByClassId = new LinkedHashMap<>();
        for (AdvancementHistory.Pick pick : picks) {
            Long classId = classIdByCardId.get(pick.subclassCardId());
            if (classId != null && heldClassIds.contains(classId)) {
                latestByClassId.remove(classId); // Keeps the map ordered by each class's latest entry.
                latestByClassId.put(classId, pick);
            }
        }
        // A character always has an original class. If every held class has an entry, the sheet was
        // rebuilt by hand, and the class with the oldest entry is the one it was rebuilt around.
        if (!latestByClassId.isEmpty() && latestByClassId.keySet().containsAll(heldClassIds)) {
            latestByClassId.remove(latestByClassId.keySet().iterator().next());
        }
        return latestByClassId;
    }

    /**
     * Finds the class of each given subclass card, including cards the sheet no longer holds because
     * they were swapped by hand for another subclass of the same class.
     */
    private Map<Long, Long> classIdsByCardId(List<Long> cardIds, CharacterSheet sheet) {
        Map<Long, Long> classIdByCardId = new HashMap<>();
        sheet.getSubclassCards().forEach(card -> classIdByCardId.put(card.getId(), DomainAccess.classIdOf(card)));
        List<Long> cardIdsNotHeld = cardIds.stream()
                .filter(cardId -> cardId != null && !classIdByCardId.containsKey(cardId))
                .toList();
        if (!cardIdsNotHeld.isEmpty()) {
            subclassCardRepository.findAllById(cardIdsNotHeld)
                    .forEach(card -> classIdByCardId.put(card.getId(), DomainAccess.classIdOf(card)));
        }
        return classIdByCardId;
    }

    /**
     * Picks the logs to delete once a level-up is undone: its own, and the older ones it replaced so
     * that they cannot count again. A replaced log stays if it is the record of a multiclass the
     * character still has.
     *
     * @param currentLevelLogs logs for the undone level, newest first
     * @param sheet the character sheet after the undo
     * @return the logs to delete
     */
    private List<CharacterAdvancementLog> logsToDeleteOnUndo(List<CharacterAdvancementLog> currentLevelLogs,
                                                             CharacterSheet sheet) {
        if (currentLevelLogs.size() == 1) {
            return currentLevelLogs;
        }
        CharacterAdvancementLog undone = currentLevelLogs.getFirst();
        List<CharacterAdvancementLog> otherLogs = characterAdvancementLogRepository
                .findByCharacterSheetIdOrderByToLevelAscIdAsc(sheet.getId()).stream()
                .filter(logEntry -> !logEntry.getId().equals(undone.getId()))
                .toList();
        Set<Long> multiclassLogIds = latestMulticlassByClassId(otherLogs, sheet).values().stream()
                .map(AdvancementHistory.Pick::logId)
                .collect(Collectors.toSet());
        return currentLevelLogs.stream()
                .filter(logEntry -> logEntry == undone || !multiclassLogIds.contains(logEntry.getId()))
                .toList();
    }

    /**
     * Lists the level caps of the extra-domain-card slots still open to a character, highest first.
     * <p>
     * A past card that no longer exists is treated as level 1, which uses up the most restrictive
     * slot and so never takes a better one away from the player.
     * </p>
     */
    private List<Integer> openExtraCardCaps(AdvancementHistory history, AdvancementSlots slots, int nextLevel) {
        List<Long> pastCardIds = history.ofType(AdvancementType.GAIN_DOMAIN_CARD).stream()
                .map(AdvancementHistory.Pick::domainCardId)
                .toList();
        Map<Long, Integer> levelByCardId = new HashMap<>();
        if (!pastCardIds.isEmpty()) {
            domainCardRepository.findAllById(pastCardIds.stream().filter(Objects::nonNull).toList())
                    .forEach(card -> levelByCardId.put(card.getId(), card.getLevel()));
        }
        List<Integer> pastCardLevels = pastCardIds.stream()
                .map(cardId -> levelByCardId.getOrDefault(cardId, 1))
                .toList();
        return slots.openExtraCardCaps(pastCardLevels, nextLevel);
    }

    /**
     * Gets the trait modifier value from a character sheet for a specific trait.
     *
     * @param sheet the character sheet
     * @param trait the trait to get
     * @return the modifier value
     */
    private int getTraitModifier(CharacterSheet sheet, Trait trait) {
        return switch (trait) {
            case AGILITY -> sheet.getAgilityModifier();
            case STRENGTH -> sheet.getStrengthModifier();
            case FINESSE -> sheet.getFinesseModifier();
            case INSTINCT -> sheet.getInstinctModifier();
            case PRESENCE -> sheet.getPresenceModifier();
            case KNOWLEDGE -> sheet.getKnowledgeModifier();
        };
    }

    /**
     * Sets the trait modifier value on a character sheet for a specific trait.
     *
     * @param sheet the character sheet
     * @param trait the trait to set
     * @param value the new modifier value
     */
    private void setTraitModifier(CharacterSheet sheet, Trait trait, int value) {
        switch (trait) {
            case AGILITY -> sheet.setAgilityModifier(value);
            case STRENGTH -> sheet.setStrengthModifier(value);
            case FINESSE -> sheet.setFinesseModifier(value);
            case INSTINCT -> sheet.setInstinctModifier(value);
            case PRESENCE -> sheet.setPresenceModifier(value);
            case KNOWLEDGE -> sheet.setKnowledgeModifier(value);
        }
    }

    /**
     * Gets the trait marked status from a character sheet for a specific trait.
     *
     * @param sheet the character sheet
     * @param trait the trait to check
     * @return true if the trait is marked
     */
    private boolean getTraitMarked(CharacterSheet sheet, Trait trait) {
        return switch (trait) {
            case AGILITY -> sheet.getAgilityMarked();
            case STRENGTH -> sheet.getStrengthMarked();
            case FINESSE -> sheet.getFinesseMarked();
            case INSTINCT -> sheet.getInstinctMarked();
            case PRESENCE -> sheet.getPresenceMarked();
            case KNOWLEDGE -> sheet.getKnowledgeMarked();
        };
    }

    /**
     * Sets the trait marked status on a character sheet for a specific trait.
     *
     * @param sheet the character sheet
     * @param trait the trait to set
     * @param value the new marked status
     */
    private void setTraitMarked(CharacterSheet sheet, Trait trait, boolean value) {
        switch (trait) {
            case AGILITY -> sheet.setAgilityMarked(value);
            case STRENGTH -> sheet.setStrengthMarked(value);
            case FINESSE -> sheet.setFinesseMarked(value);
            case INSTINCT -> sheet.setInstinctMarked(value);
            case PRESENCE -> sheet.setPresenceMarked(value);
            case KNOWLEDGE -> sheet.setKnowledgeMarked(value);
        }
    }

    /**
     * Builds the list of advancements offered to a character, including those with no picks left.
     *
     * @param sheet the character sheet the advancements are offered to
     * @param nextTier the target tier
     * @param slots the character's open advancement slots
     * @return list of available advancements
     */
    private List<AvailableAdvancement> buildAvailableAdvancements(CharacterSheet sheet, int nextTier,
                                                                  AdvancementSlots slots) {
        List<AvailableAdvancement> available = new ArrayList<>();
        boolean hasComboStrike = hasComboStrikeFeature(sheet);

        for (AdvancementType type : AdvancementType.values()) {
            if (type.getMinTier() > nextTier) continue;
            // FEATURE_DOMAIN_CARD is not a player-selectable advancement — the client injects
            // it based on the subclass feature's BONUS_DOMAIN_CARD_SELECTIONS modifier.
            if (type == AdvancementType.FEATURE_DOMAIN_CARD) continue;
            // UPGRADE_COMBO_DIE only applies to characters that actually have a Combo Die,
            // which is granted by the Brawler "Combo Strike" class feature.
            if (type == AdvancementType.UPGRADE_COMBO_DIE && !hasComboStrike) continue;

            List<AdvancementType> mutuallyExclusiveWith;
            if (type == AdvancementType.UPGRADE_SUBCLASS) {
                mutuallyExclusiveWith = List.of(AdvancementType.MULTICLASS);
            } else if (type == AdvancementType.MULTICLASS) {
                mutuallyExclusiveWith = List.of(AdvancementType.UPGRADE_SUBCLASS);
            } else {
                mutuallyExclusiveWith = List.of();
            }

            available.add(AvailableAdvancement.builder()
                    .type(type)
                    .description(type.getDescription())
                    .cost(type.getCost())
                    .limitPerTier(type.getLimitPerTier())
                    .usedInTier(slots.usedInTier(type))
                    .remaining(slots.remaining(type))
                    .mutuallyExclusiveWith(mutuallyExclusiveWith)
                    .unavailableReason(slots.unavailableReason(type))
                    .build());
        }

        return available;
    }

    /**
     * Validates the entire level-up request.
     *
     * @param request the level-up request
     * @param sheet the character sheet
     * @param nextTier the target tier
     * @param history every advancement taken so far
     * @param slots the character's open advancement slots
     * @param pastMulticlasses the multiclasses the character already has
     * @param isTierTransition whether this is a tier transition
     * @param nextLevel the target level
     * @param eligibleCompanions companions that advance with this level-up
     */
    private void validateLevelUpRequest(LevelUpRequest request, CharacterSheet sheet,
                                        int nextTier, AdvancementHistory history,
                                        AdvancementSlots slots, List<DomainAccess.Multiclass> pastMulticlasses,
                                        boolean isTierTransition, int nextLevel,
                                        List<Companion> eligibleCompanions) {
        if (request.getAdvancements() == null) {
            throw new IllegalStateException("Advancements are required");
        }

        // Partition player-chosen entries from feature-granted entries. Only player entries
        // fill slots and are subject to the usage limits.
        List<AdvancementChoice> playerEntries = request.getAdvancements().stream()
                .filter(c -> c.getType() != AdvancementType.FEATURE_DOMAIN_CARD)
                .toList();
        List<AdvancementChoice> featureEntries = request.getAdvancements().stream()
                .filter(c -> c.getType() == AdvancementType.FEATURE_DOMAIN_CARD)
                .toList();

        int slotsFilled = playerEntries.stream().mapToInt(choice -> choice.getType().getCost()).sum();
        if (slotsFilled != AdvancementSlots.SLOTS_PER_LEVEL_UP) {
            throw new IllegalStateException("Exactly " + AdvancementSlots.SLOTS_PER_LEVEL_UP
                    + " advancement slots must be filled, but this request fills " + slotsFilled);
        }

        if (isTierTransition && (request.getNewExperienceDescription() == null || request.getNewExperienceDescription().isBlank())) {
            throw new IllegalStateException("New experience description is required for tier transitions");
        }

        // Count types in this request (player entries only — feature entries are not limit-counted).
        Map<AdvancementType, Integer> requestCounts = new EnumMap<>(AdvancementType.class);
        for (AdvancementChoice choice : playerEntries) {
            requestCounts.merge(choice.getType(), 1, Integer::sum);
        }

        // Subclass cards held as the request is worked through, so that a second upgrade builds on
        // the first and a new class counts towards domain access straight away.
        List<SubclassCard> heldSubclassCards = new ArrayList<>(sheet.getSubclassCards());
        List<DomainAccess.Multiclass> multiclasses = new ArrayList<>(pastMulticlasses);

        for (AdvancementChoice choice : playerEntries) {
            AdvancementType type = choice.getType();

            // Check tier availability
            if (type.getMinTier() > nextTier) {
                throw new IllegalStateException("Advancement " + type + " is not available in tier " + nextTier);
            }

            // Check remaining usage
            int remaining = slots.remaining(type);
            int requested = requestCounts.get(type);
            if (requested > remaining) {
                String reason = slots.unavailableReason(type);
                throw new IllegalStateException("Advancement " + type + " exceeds tier limits: " + remaining +
                        " remaining, " + requested + " requested" + (reason != null ? ". " + reason : ""));
            }

            // Type-specific validation
            switch (type) {
                case BOOST_TRAITS -> validateBoostTraits(choice, sheet, nextLevel);
                case BOOST_EXPERIENCES -> validateBoostExperiences(choice, sheet, isTierTransition);
                case UPGRADE_SUBCLASS -> heldSubclassCards.add(validateUpgradeSubclass(choice, heldSubclassCards));
                case MULTICLASS -> {
                    DomainAccess currentAccess = DomainAccess.of(heldSubclassCards, multiclasses, nextLevel);
                    SubclassCard newClassCard = validateMulticlass(choice, sheet, currentAccess);
                    heldSubclassCards.add(newClassCard);
                    multiclasses.add(new DomainAccess.Multiclass(
                            DomainAccess.classIdOf(newClassCard), choice.getMulticlassDomainId()));
                }
                case UPGRADE_COMBO_DIE -> validateUpgradeComboDie(sheet);
                default -> { /* The rest need no extra validation here; domain cards are checked below */ }
            }
        }

        // Cross-validation for duplicate advancement types in the same request
        if (requestCounts.getOrDefault(AdvancementType.BOOST_TRAITS, 0) == 2) {
            Set<Trait> allTraits = new HashSet<>();
            int totalTraitCount = 0;
            for (AdvancementChoice choice : playerEntries) {
                if (choice.getType() == AdvancementType.BOOST_TRAITS) {
                    allTraits.addAll(choice.getTraits());
                    totalTraitCount += choice.getTraits().size();
                }
            }
            if (allTraits.size() < totalTraitCount) {
                throw new IllegalStateException("Traits must be distinct across both BOOST_TRAITS choices");
            }
        }

        DomainAccess domainAccess = DomainAccess.of(heldSubclassCards, multiclasses, nextLevel);
        validateDomainCards(request, sheet, playerEntries, featureEntries, domainAccess,
                openExtraCardCaps(history, slots, nextLevel));

        // Validate companion Training picks
        int picksAvailable = computeCompanionPicksAvailable(sheet, playerEntries);
        validateCompanionTrainingChoices(request.getCompanionTrainings(), eligibleCompanions, picksAvailable);

        // Validate companion Experience grants (tier transitions only, silently ignored otherwise)
        if (isTierTransition) {
            List<Companion> companionExperienceEligible = companionExperienceEligibleCompanions(sheet, eligibleCompanions);
            validateCompanionExperienceGrants(request.getCompanionExperiences(), companionExperienceEligible);
        }

        // Validate newCompanionId (companion created/restored by a Companion-granting multiclass)
        validateNewCompanionId(request.getNewCompanionId(), sheet, playerEntries);
    }

    // ==================== COMPANION HELPER METHODS ====================

    /**
     * Returns a character's companions eligible to advance this level-up: active
     * (not soft-deleted) and with {@code advancesOnLevelUp} set.
     * <p>
     * Must be called before any mutation in {@link #levelUp} -- a companion this same
     * level-up creates or restores is intentionally absent from this snapshot, which is what
     * gives it no Training pick and no Experience grant on the level-up that granted it
     * (plan section 3.1).
     * </p>
     *
     * @param sheet the character sheet
     * @return the character's eligible companions, empty if none
     */
    private List<Companion> getEligibleCompanions(CharacterSheet sheet) {
        return companionRepository.findActiveByCharacterSheetId(sheet.getId()).stream()
                .filter(companion -> Boolean.TRUE.equals(companion.getAdvancesOnLevelUp()))
                .toList();
    }

    /**
     * Checks whether a subclass card carries a subclass feature with a given name.
     * <p>
     * Detection is by feature name and type rather than by card/subclass id, so homebrew
     * subclasses reprinting the same feature text work identically -- mirrors
     * {@link #hasComboStrikeFeature(CharacterSheet)}'s existing name-based detection.
     * </p>
     *
     * @param card the subclass card to inspect
     * @param featureName the feature name to match, case/whitespace-insensitive
     * @return true if the card has a {@code SUBCLASS}-type feature with that name
     */
    private boolean hasFeatureNamed(SubclassCard card, String featureName) {
        if (card == null || card.getFeatures() == null) {
            return false;
        }
        for (Feature feature : card.getFeatures()) {
            if (feature != null && feature.getFeatureType() == FeatureType.SUBCLASS
                    && feature.getName() != null && featureName.equalsIgnoreCase(feature.getName().trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Determines whether a character actually has the Companion feature -- Beastbound's
     * foundation feature (core-01:1249), which is what grants the right to "choose a level-up
     * option for your companion" each level-up, not merely owning an active companion (e.g. a
     * GM-granted pet on a Wizard).
     * <p>
     * Detection is by feature name + {@code featureType == SUBCLASS}, mirroring
     * {@link #findCompanionGrantingCard} -- there is a same-named {@code BEASTFORM} feature in
     * production data, so the type check is load-bearing, not redundant.
     * </p>
     *
     * @param sheet the character sheet to inspect
     * @return true if any of the character's subclass cards carries the Companion feature
     */
    private boolean hasCompanionFeature(CharacterSheet sheet) {
        for (SubclassCard card : sheet.getSubclassCards()) {
            if (hasFeatureNamed(card, COMPANION_FEATURE_NAME)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Narrows a companion Experience-grant candidate list down to those actually eligible for
     * the automatic tier-transition grant: the printed rule ("whenever you gain a new
     * Experience, your companion also gains one", core-01:1319) is a build step on the Ranger
     * Companion sheet, which only the Companion feature (see {@link #hasCompanionFeature}) puts
     * in a character's hands -- same gate as the Training pick, reusing the same detection
     * rather than a second one.
     *
     * @param sheet the character sheet, checked for the Companion feature
     * @param eligibleCompanions companions otherwise eligible this level-up (active,
     *                            {@code advancesOnLevelUp})
     * @return {@code eligibleCompanions} unchanged if the character has the Companion feature,
     *         otherwise an empty list
     */
    private List<Companion> companionExperienceEligibleCompanions(CharacterSheet sheet, List<Companion> eligibleCompanions) {
        return hasCompanionFeature(sheet) ? eligibleCompanions : List.of();
    }

    /**
     * Computes how many companion Training picks are available this level-up.
     * <p>
     * Zero if the character does not have the Companion feature (see
     * {@link #hasCompanionFeature}) -- otherwise baseline 1, +1 if an {@code UPGRADE_SUBCLASS}
     * choice this request targets a card carrying "Expert Training", +2 for "Advanced Training".
     * Only {@code UPGRADE_SUBCLASS} is scanned -- {@code MULTICLASS} only ever grants a
     * foundation card ({@link #validateMulticlass}), and these are Specialization/Mastery
     * features, so they can never appear there. Applied identically to every eligible companion;
     * an individual companion's own {@code advancesOnLevelUp} opt-out is enforced separately by
     * {@link #getEligibleCompanions} -- the two conditions are ANDed, not substitutes for each
     * other.
     * </p>
     *
     * @param sheet the character sheet, used only to gate on {@link #hasCompanionFeature}
     * @param playerEntries this request's player-chosen advancement choices
     * @return the number of Training picks available this level-up, per eligible companion
     */
    private int computeCompanionPicksAvailable(CharacterSheet sheet, List<AdvancementChoice> playerEntries) {
        if (!hasCompanionFeature(sheet)) {
            return 0;
        }
        int picks = 1;
        for (AdvancementChoice choice : playerEntries) {
            if (choice.getType() != AdvancementType.UPGRADE_SUBCLASS || choice.getSubclassCardId() == null) {
                continue;
            }
            SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId()).orElse(null);
            if (hasFeatureNamed(card, ADVANCED_TRAINING_FEATURE_NAME)) {
                picks += 2;
            } else if (hasFeatureNamed(card, EXPERT_TRAINING_FEATURE_NAME)) {
                picks += 1;
            }
        }
        return picks;
    }

    /**
     * Finds the subclass card, among this request's {@code MULTICLASS} choices, that grants
     * the "Companion" feature.
     *
     * @param playerEntries this request's player-chosen advancement choices
     * @return the Companion-granting foundation card, or null if none of this request's
     *         multiclass choices grants one
     */
    private SubclassCard findCompanionGrantingCard(List<AdvancementChoice> playerEntries) {
        for (AdvancementChoice choice : playerEntries) {
            if (choice.getType() != AdvancementType.MULTICLASS || choice.getSubclassCardId() == null) {
                continue;
            }
            SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId()).orElse(null);
            if (hasFeatureNamed(card, COMPANION_FEATURE_NAME)) {
                return card;
            }
        }
        return null;
    }

    /**
     * Validates the Training picks submitted for eligible companions.
     * <p>
     * Every eligible companion must have exactly {@code picksAvailable} picks; every pick's
     * legality is checked by {@link CompanionTrainingValidator#validatePick} against a
     * disposable "shadow" copy of the companion -- sharing the real base stats and Experience
     * set, but a cloned {@code trainings} collection -- so that a cap check for the second pick
     * in one request correctly accounts for the first, without mutating the real managed
     * entity before the request is known to be fully valid.
     * </p>
     *
     * @param choices this request's companion Training picks, may be null
     * @param eligibleCompanions companions eligible to receive picks this level-up
     * @param picksAvailable how many picks each eligible companion must have, from
     *                        {@link #computeCompanionPicksAvailable}
     * @throws IllegalStateException if a choice targets an ineligible/unknown companion, if any
     *         eligible companion doesn't have exactly {@code picksAvailable} choices, or if any
     *         individual pick is illegal
     */
    private void validateCompanionTrainingChoices(List<CompanionTrainingChoice> choices,
                                                   List<Companion> eligibleCompanions, int picksAvailable) {
        Map<Long, List<CompanionTrainingChoice>> byCompanion = choices == null ? Map.of() :
                choices.stream().collect(Collectors.groupingBy(CompanionTrainingChoice::getCompanionId));

        Set<Long> eligibleIds = eligibleCompanions.stream().map(Companion::getId).collect(Collectors.toSet());
        for (Long companionId : byCompanion.keySet()) {
            if (!eligibleIds.contains(companionId)) {
                throw new IllegalStateException("Companion " + companionId + " is not eligible for Training this level-up");
            }
        }

        for (Companion companion : eligibleCompanions) {
            List<CompanionTrainingChoice> companionChoices = byCompanion.getOrDefault(companion.getId(), List.of());
            if (companionChoices.size() != picksAvailable) {
                throw new IllegalStateException("Companion " + companion.getId() + " requires exactly " +
                        picksAvailable + " Training pick(s) this level-up, got " + companionChoices.size());
            }

            Companion shadow = Companion.builder()
                    .baseEvasion(companion.getBaseEvasion())
                    .baseDamageDice(companion.getBaseDamageDice())
                    .baseAttackRange(companion.getBaseAttackRange())
                    .baseStressMax(companion.getBaseStressMax())
                    .stressMarked(companion.getStressMarked())
                    .trainings(new HashSet<>(companion.getTrainings()))
                    .experiences(companion.getExperiences())
                    .build();
            for (CompanionTrainingChoice choice : companionChoices) {
                CompanionTrainingValidator.validatePick(shadow, choice.getOption(), choice.getViciousAxis(), choice.getTargetExperienceId());
                shadow.getTrainings().add(CompanionTraining.builder()
                        .option(choice.getOption())
                        .viciousAxis(choice.getViciousAxis())
                        .build());
            }
        }
    }

    /**
     * Validates the automatic tier-transition Experience grants submitted for eligible
     * companions. Only called when this level-up is a tier transition.
     *
     * @param grants this request's companion Experience grants, may be null
     * @param eligibleCompanions companions eligible to receive a grant this level-up -- already
     *                            narrowed by the caller via
     *                            {@link #companionExperienceEligibleCompanions}, so a grant
     *                            submitted for a companion on a character without the Companion
     *                            feature is rejected here as "not eligible", same as any other
     *                            unknown companion id
     * @throws IllegalStateException if a grant targets an ineligible/unknown companion, if any
     *         eligible companion doesn't have exactly one grant, or if a companion is already
     *         at the Experience cap
     */
    private void validateCompanionExperienceGrants(List<CompanionExperienceGrant> grants,
                                                    List<Companion> eligibleCompanions) {
        Map<Long, List<CompanionExperienceGrant>> byCompanion = grants == null ? Map.of() :
                grants.stream().collect(Collectors.groupingBy(CompanionExperienceGrant::getCompanionId));

        Set<Long> eligibleIds = eligibleCompanions.stream().map(Companion::getId).collect(Collectors.toSet());
        for (Long companionId : byCompanion.keySet()) {
            if (!eligibleIds.contains(companionId)) {
                throw new IllegalStateException(
                        "Companion " + companionId + " is not eligible for an Experience grant this level-up");
            }
        }

        for (Companion companion : eligibleCompanions) {
            List<CompanionExperienceGrant> companionGrants = byCompanion.getOrDefault(companion.getId(), List.of());
            if (companionGrants.size() != 1) {
                throw new IllegalStateException("Companion " + companion.getId() +
                        " requires exactly 1 Experience grant on a tier transition, got " + companionGrants.size());
            }
            if (companion.getExperiences().size() >= Companion.MAX_EXPERIENCES) {
                throw new IllegalStateException("Companion " + companion.getId() +
                        " is already at the maximum of " + Companion.MAX_EXPERIENCES + " Experiences");
            }
        }
    }

    /**
     * Validates {@code newCompanionId}: the companion this level-up is associating with a
     * newly-granted Companion feature, either a freshly created ({@code origin = MANUAL})
     * companion or a previously soft-deleted ({@code origin = SUBCLASS_FEATURE}, matching
     * {@code originSubclassCard}) one being restored.
     *
     * @param newCompanionId the submitted companion id, may be null
     * @param sheet the character sheet
     * @param playerEntries this request's player-chosen advancement choices
     * @throws EntityNotFoundException if {@code newCompanionId} does not reference a companion
     * @throws IllegalStateException if no advancement this request grants the Companion
     *         feature, the companion belongs to a different sheet, or it is in neither the
     *         fresh nor the restorable state for the granting card
     */
    private void validateNewCompanionId(Long newCompanionId, CharacterSheet sheet, List<AdvancementChoice> playerEntries) {
        if (newCompanionId == null) {
            return;
        }
        SubclassCard grantingCard = findCompanionGrantingCard(playerEntries);
        if (grantingCard == null) {
            throw new IllegalStateException(
                    "newCompanionId was provided but no advancement this level-up grants the Companion feature");
        }

        Companion companion = companionRepository.findById(newCompanionId)
                .orElseThrow(() -> new EntityNotFoundException("Companion not found with id: " + newCompanionId));
        if (!companion.getCharacterSheet().getId().equals(sheet.getId())) {
            throw new IllegalStateException("Companion " + newCompanionId + " does not belong to this character sheet");
        }

        boolean freshCase = !companion.isDeleted() && companion.getOrigin() == CompanionOrigin.MANUAL;
        boolean restoreCase = companion.isDeleted() && companion.getOrigin() == CompanionOrigin.SUBCLASS_FEATURE
                && companion.getOriginSubclassCard() != null
                && companion.getOriginSubclassCard().getId().equals(grantingCard.getId());
        if (!freshCase && !restoreCase) {
            throw new IllegalStateException(
                    "Companion " + newCompanionId + " is not eligible to be granted by this level-up");
        }
    }

    /**
     * Builds one companion's Training-options entry for {@link #getLevelUpOptions}.
     *
     * @param companion the eligible companion
     * @param picksAvailable the baseline picks available (always 1 here; see
     *                        {@link CompanionLevelUpOptionsResponse#getPicksAvailable()})
     * @return the companion's Training options entry
     */
    private CompanionLevelUpOptionsResponse toCompanionLevelUpOption(Companion companion, int picksAvailable) {
        Map<CompanionTrainingOption, Integer> remaining = CompanionDerivationService.remainingByOption(companion);
        List<AvailableCompanionTrainingOption> availableOptions = Arrays.stream(CompanionTrainingOption.values())
                .map(option -> AvailableCompanionTrainingOption.builder()
                        .option(option)
                        .remaining(remaining.getOrDefault(option, 0))
                        .build())
                .toList();

        return CompanionLevelUpOptionsResponse.builder()
                .companionId(companion.getId())
                .name(companion.getName())
                // The player picks the target of an INTELLIGENT training from these Experiences.
                .currentStats(companionService.toResponse(companion, Set.of("experiences")))
                .availableOptions(availableOptions)
                .picksAvailable(picksAvailable)
                .build();
    }

    // ==================== END COMPANION HELPER METHODS ====================

    private void validateBoostTraits(AdvancementChoice choice, CharacterSheet sheet, int nextLevel) {
        if (choice.getTraits() == null || choice.getTraits().size() != 2) {
            throw new IllegalStateException("BOOST_TRAITS requires exactly 2 traits");
        }
        if (choice.getTraits().get(0) == choice.getTraits().get(1)) {
            throw new IllegalStateException("BOOST_TRAITS requires two different traits");
        }
        // Trait marks are cleared at levels 5 and 8 (entering Tier 3 and Tier 4),
        // so previously marked traits can be re-selected during those tier upgrades.
        boolean marksWillBeCleared = (nextLevel == 5 || nextLevel == 8);
        for (Trait trait : choice.getTraits()) {
            if (getTraitMarked(sheet, trait) && !marksWillBeCleared) {
                throw new IllegalStateException("Trait " + trait + " is already marked");
            }
        }
    }

    private void validateBoostExperiences(AdvancementChoice choice, CharacterSheet sheet, boolean isTierTransition) {
        if (Boolean.TRUE.equals(choice.getBoostNewExperience())) {
            if (!isTierTransition) {
                throw new IllegalStateException("boostNewExperience is only valid during tier transitions");
            }
            if (choice.getExperienceIds() == null || choice.getExperienceIds().size() != 1) {
                throw new IllegalStateException("BOOST_EXPERIENCES with boostNewExperience requires exactly 1 experience ID");
            }
        } else {
            if (choice.getExperienceIds() == null || choice.getExperienceIds().size() != 2) {
                throw new IllegalStateException("BOOST_EXPERIENCES requires exactly 2 experience IDs");
            }
            if (Objects.equals(choice.getExperienceIds().get(0), choice.getExperienceIds().get(1))) {
                throw new IllegalStateException("BOOST_EXPERIENCES requires two different experiences");
            }
        }
        for (Long expId : choice.getExperienceIds()) {
            boolean belongs = sheet.getExperiences().stream().anyMatch(e -> e.getId().equals(expId));
            if (!belongs) {
                throw new IllegalStateException("Experience " + expId + " does not belong to this character");
            }
        }
    }

    /**
     * Validates every domain card this request adds: extra cards, feature-granted cards, the
     * end-of-level card and the traded-in card.
     *
     * @param request the level-up request
     * @param sheet the character sheet
     * @param playerEntries the player-chosen advancements
     * @param featureEntries the feature-granted advancements
     * @param domainAccess the character's domain access, including a class added by this request
     * @param extraCardCaps level caps of the open extra-card slots, highest first
     */
    private void validateDomainCards(LevelUpRequest request, CharacterSheet sheet,
                                     List<AdvancementChoice> playerEntries, List<AdvancementChoice> featureEntries,
                                     DomainAccess domainAccess, List<Integer> extraCardCaps) {
        Set<Long> chosenCardIds = new HashSet<>();

        List<Integer> extraCardLevels = new ArrayList<>();
        for (AdvancementChoice choice : playerEntries) {
            if (choice.getType() == AdvancementType.GAIN_DOMAIN_CARD) {
                extraCardLevels.add(validateNewDomainCard(choice, sheet, domainAccess, chosenCardIds).getLevel());
            }
        }
        // Pair the highest card with the most permissive slot, so any workable assignment passes.
        extraCardLevels.sort(Comparator.reverseOrder());
        for (int i = 0; i < extraCardLevels.size(); i++) {
            if (extraCardLevels.get(i) > extraCardCaps.get(i)) {
                throw new IllegalStateException("Domain card level exceeds cap of " + extraCardCaps.get(i) +
                        " for the open extra domain card slot");
            }
        }

        for (AdvancementChoice choice : featureEntries) {
            validateNewDomainCard(choice, sheet, domainAccess, chosenCardIds);
        }

        if (request.getTrades() != null && !request.getTrades().isEmpty()) {
            if (request.getTrades().size() > 1) {
                throw new IllegalStateException("Only one domain card trade is allowed per level-up");
            }
            validateTrade(request.getTrades().getFirst(), sheet, domainAccess, chosenCardIds);
        }

        if (request.getNewDomainCardId() != null) {
            validateNewDomainCard(request.getNewDomainCardId(), sheet, domainAccess, chosenCardIds);
        }
    }

    private DomainCard validateNewDomainCard(AdvancementChoice choice, CharacterSheet sheet,
                                             DomainAccess domainAccess, Set<Long> chosenCardIds) {
        if (choice.getDomainCardId() == null) {
            throw new IllegalStateException(choice.getType() + " requires a domainCardId");
        }
        return validateNewDomainCard(choice.getDomainCardId(), sheet, domainAccess, chosenCardIds);
    }

    /**
     * Validates one card the character wants to add and records it as chosen.
     * <p>
     * Ownership is checked by query rather than through the sheet's own collection: loading that
     * collection here would leave it stale once {@link #levelUp} adds and removes cards.
     * </p>
     */
    private DomainCard validateNewDomainCard(Long cardId, CharacterSheet sheet,
                                             DomainAccess domainAccess, Set<Long> chosenCardIds) {
        DomainCard card = domainCardRepository.findById(cardId)
                .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + cardId));
        Integer maxLevel = domainAccess.maxLevelByDomainId().get(card.getAssociatedDomain().getId());
        if (maxLevel == null) {
            throw new IllegalStateException("Domain card is not from an accessible domain");
        }
        if (card.getLevel() > maxLevel) {
            throw new IllegalStateException("Domain card level exceeds cap of " + maxLevel);
        }
        if (!chosenCardIds.add(cardId)) {
            throw new IllegalStateException("Domain card " + cardId + " is chosen more than once");
        }
        if (characterSheetDomainCardRepository
                .findByCharacterSheetIdAndDomainCardId(sheet.getId(), cardId).isPresent()) {
            throw new IllegalStateException("Character already owns domain card " + cardId);
        }
        return card;
    }

    private SubclassCard validateUpgradeSubclass(AdvancementChoice choice, List<SubclassCard> heldCards) {
        if (choice.getSubclassCardId() == null) {
            throw new IllegalStateException("UPGRADE_SUBCLASS requires a subclassCardId");
        }
        SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId())
                .orElseThrow(() -> new EntityNotFoundException("SubclassCard not found with id: " + choice.getSubclassCardId()));

        // Card's path must match an existing subclass card's path
        boolean pathMatch = heldCards.stream()
                .anyMatch(sc -> sc.getSubclassPath().getId().equals(card.getSubclassPath().getId()));
        if (!pathMatch) {
            throw new IllegalStateException("Subclass card's path does not match any of the character's existing subclass paths");
        }

        // Card level must be the next level up
        SubclassLevel expectedLevel = getNextSubclassLevel(heldCards, card.getSubclassPath().getId());
        if (expectedLevel == null || card.getLevel() != expectedLevel) {
            throw new IllegalStateException("Subclass card is not the next level in the path");
        }
        return card;
    }

    private SubclassCard validateMulticlass(AdvancementChoice choice, CharacterSheet sheet, DomainAccess currentAccess) {
        if (choice.getSubclassCardId() == null) {
            throw new IllegalStateException("MULTICLASS requires a subclassCardId");
        }
        if (choice.getMulticlassDomainId() == null) {
            throw new IllegalStateException("MULTICLASS requires a multiclassDomainId");
        }
        SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId())
                .orElseThrow(() -> new EntityNotFoundException("SubclassCard not found with id: " + choice.getSubclassCardId()));

        if (card.getLevel() != SubclassLevel.FOUNDATION) {
            throw new IllegalStateException("MULTICLASS requires a FOUNDATION level subclass card");
        }

        // Must be from a class the character doesn't already have
        Long newClassId = card.getSubclassPath().getAssociatedClass().getId();
        boolean hasClass = sheet.getSubclassCards().stream()
                .anyMatch(sc -> sc.getSubclassPath().getAssociatedClass().getId().equals(newClassId));
        if (hasClass) {
            throw new IllegalStateException("Character already has a subclass from this class");
        }

        if (!DomainAccess.domainIdsOf(card).contains(choice.getMulticlassDomainId())) {
            throw new IllegalStateException("The chosen multiclass domain does not belong to the new class");
        }
        if (currentAccess.includes(choice.getMulticlassDomainId())) {
            throw new IllegalStateException("Character already has access to the chosen multiclass domain");
        }
        return card;
    }

    /**
     * Validates that a character has a Combo Die and that it can still be stepped up.
     * <p>
     * The usage limit (once per tier) is already enforced generically in
     * {@link #validateLevelUpRequest}; this guards against characters without the granting
     * feature and against stepping past the largest available die size.
     * </p><p>
     * Note the printed ceiling is lower than this guard: the die starts at d4 and steps once per
     * tier across 4 tiers, so play can only reach d12. The check is against the largest
     * {@link DiceType} rather than d12 so that it stays correct if the tier count or the
     * per-tier allowance ever changes, rather than silently permitting growth past the rules.
     * </p>
     *
     * @param sheet the character sheet
     * @throws IllegalStateException if the character has no Combo Die, or it is already at its
     *         maximum size
     */
    private void validateUpgradeComboDie(CharacterSheet sheet) {
        if (!hasComboStrikeFeature(sheet)) {
            throw new IllegalStateException("Only characters with the Combo Strike feature have a Combo Die to upgrade");
        }
        DiceType currentDie = sheet.getComboDie() != null ? sheet.getComboDie() : DiceType.D4;
        if (currentDie.ordinal() >= DiceType.values().length - 1) {
            throw new IllegalStateException("Combo Die is already at its maximum size (" + currentDie.getCode() + ")");
        }
    }

    /**
     * Determines whether a character has the Brawler "Combo Strike" class feature, which is what
     * grants the Combo Die.
     * <p>
     * Detection is by feature name rather than by class identity so that multiclass characters and
     * homebrew classes reprinting the feature qualify too. This mirrors the frontend's check in
     * {@code hf-class-resource-access.utils.ts}.
     * </p>
     *
     * @param sheet the character sheet to inspect
     * @return true when any of the character's classes has a class feature named "Combo Strike",
     *         compared case-insensitively and ignoring surrounding whitespace
     */
    private boolean hasComboStrikeFeature(CharacterSheet sheet) {
        for (SubclassCard card : sheet.getSubclassCards()) {
            SubclassPath path = card.getSubclassPath();
            if (path == null || path.getAssociatedClass() == null) {
                continue;
            }
            Set<Feature> classFeatures = path.getAssociatedClass().getClassFeatures();
            if (classFeatures == null) {
                continue;
            }
            for (Feature feature : classFeatures) {
                if (feature != null && feature.getName() != null
                        && COMBO_STRIKE_FEATURE_NAME.equalsIgnoreCase(feature.getName().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Validates a trade: one owned card for one new card of the same level or lower.
     */
    private void validateTrade(DomainCardTradeRequest trade, CharacterSheet sheet,
                               DomainAccess domainAccess, Set<Long> chosenCardIds) {
        if (trade == null) {
            throw new IllegalStateException("A trade must not be null");
        }
        if (trade.getTradeOutCardIds().size() != 1 || trade.getTradeInCardIds().size() != 1) {
            throw new IllegalStateException("A trade must exchange exactly one card for one card");
        }
        Long outId = trade.getTradeOutCardIds().getFirst();
        Long inId = trade.getTradeInCardIds().getFirst();
        if (outId == null || inId == null) {
            throw new IllegalStateException("A trade must name both cards");
        }
        DomainCard outCard = characterSheetDomainCardRepository
                .findByCharacterSheetIdAndDomainCardId(sheet.getId(), outId)
                .map(CharacterSheetDomainCard::getDomainCard)
                .orElseThrow(() -> new IllegalStateException(
                        "Traded-out card " + outId + " does not belong to this character"));
        DomainCard inCard = validateNewDomainCard(inId, sheet, domainAccess, chosenCardIds);
        if (inCard.getLevel() > outCard.getLevel()) {
            throw new IllegalStateException("Traded-in card level cannot be higher than the traded-out card's level");
        }
    }

    /**
     * Gets the next subclass level in a path, or null once the character holds its mastery card.
     */
    private SubclassLevel getNextSubclassLevel(List<SubclassCard> heldCards, Long pathId) {
        Set<SubclassLevel> heldLevels = heldCards.stream()
                .filter(card -> card.getSubclassPath().getId().equals(pathId))
                .map(SubclassCard::getLevel)
                .collect(Collectors.toSet());
        return Stream.of(SubclassLevel.FOUNDATION, SubclassLevel.SPECIALIZATION, SubclassLevel.MASTERY)
                .filter(level -> !heldLevels.contains(level))
                .findFirst()
                .orElse(null);
    }

    /**
     * Snapshots previous values needed for undo.
     */
    private Map<String, Object> snapshotPreviousValues(CharacterSheet sheet, LevelUpRequest request,
                                                         List<Companion> eligibleCompanions) {
        Map<String, Object> prev = new LinkedHashMap<>();
        prev.put("proficiency", sheet.getProficiency());
        prev.put("evasion", sheet.getEvasion());
        prev.put("hitPointMax", sheet.getHitPointMax());
        prev.put("stressMax", sheet.getStressMax());

        // Snapshot trait modifiers and marks for traits being boosted
        Map<String, Integer> traitModifiers = new LinkedHashMap<>();
        Map<String, Boolean> traitMarks = new LinkedHashMap<>();
        for (Trait t : Trait.values()) {
            traitModifiers.put(t.name(), getTraitModifier(sheet, t));
            traitMarks.put(t.name(), getTraitMarked(sheet, t));
        }
        prev.put("traitModifiers", traitModifiers);
        prev.put("traitMarks", traitMarks);

        // Snapshot experience modifiers
        Map<String, Integer> experienceModifiers = new LinkedHashMap<>();
        for (AdvancementChoice choice : request.getAdvancements()) {
            if (choice.getType() == AdvancementType.BOOST_EXPERIENCES && choice.getExperienceIds() != null) {
                for (Long expId : choice.getExperienceIds()) {
                    sheet.getExperiences().stream()
                            .filter(e -> e.getId().equals(expId))
                            .findFirst()
                            .ifPresent(exp -> experienceModifiers.put(expId.toString(), exp.getModifier()));
                }
            }
        }
        prev.put("experienceModifiers", experienceModifiers);

        // Snapshot companion experience modifiers for INTELLIGENT training picks (searches every
        // eligible companion's own Experiences, since INTELLIGENT cannot target a different
        // companion's Experience -- CompanionTrainingValidator enforces that at apply time).
        Map<String, Integer> companionExperienceModifiers = new LinkedHashMap<>();
        if (request.getCompanionTrainings() != null) {
            for (CompanionTrainingChoice choice : request.getCompanionTrainings()) {
                if (choice.getOption() != CompanionTrainingOption.INTELLIGENT || choice.getTargetExperienceId() == null) {
                    continue;
                }
                for (Companion companion : eligibleCompanions) {
                    companion.getExperiences().stream()
                            .filter(e -> e.getId().equals(choice.getTargetExperienceId()))
                            .findFirst()
                            .ifPresent(exp -> companionExperienceModifiers.put(exp.getId().toString(), exp.getModifier()));
                }
            }
        }
        prev.put("companionExperienceModifiers", companionExperienceModifiers);

        return prev;
    }

    /**
     * Applies tier transition achievements.
     */
    private void applyTierAchievements(CharacterSheet sheet, LevelUpRequest request, int nextLevel,
                                        Map<String, Object> tierAchievements, List<String> appliedChanges,
                                        Authentication auth) {
        // Create new experience
        com.aboff.core.security.CustomUserDetails userDetails =
                (com.aboff.core.security.CustomUserDetails) auth.getPrincipal();
        com.aboff.core.model.entity.User owner = userDetails.getUser();

        Experience newExp = Experience.builder()
                .characterSheet(sheet)
                .createdBy(owner)
                .description(request.getNewExperienceDescription())
                .modifier(2)
                .build();
        Experience savedExp = experienceRepository.save(newExp);
        sheet.getExperiences().add(savedExp);
        tierAchievements.put("experienceCreatedId", savedExp.getId());
        appliedChanges.add("New experience: '" + request.getNewExperienceDescription() + "' (+2)");

        // Increment proficiency
        sheet.setProficiency(sheet.getProficiency() + 1);
        tierAchievements.put("proficiencyIncremented", true);
        appliedChanges.add("+1 proficiency");

        // Clear trait marks at levels 5 and 8 (entering Tier 3 and Tier 4)
        if (nextLevel == 5 || nextLevel == 8) {
            Map<String, Boolean> previousTraitMarks = new LinkedHashMap<>();
            for (Trait trait : Trait.values()) {
                previousTraitMarks.put(trait.name(), getTraitMarked(sheet, trait));
                setTraitMarked(sheet, trait, false);
            }
            tierAchievements.put("traitsCleared", true);
            tierAchievements.put("previousTraitMarks", previousTraitMarks);
            appliedChanges.add("Cleared all trait marks");
        }
    }

    /**
     * Applies a single advancement choice and returns the data map for logging.
     */
    private Map<String, Object> applyAdvancement(CharacterSheet sheet, AdvancementChoice choice,
                                                   List<String> appliedChanges, Long newTierExperienceId) {
        Map<String, Object> advData = new LinkedHashMap<>();
        advData.put("type", choice.getType().name());

        switch (choice.getType()) {
            case BOOST_TRAITS -> {
                List<String> traitNames = new ArrayList<>();
                for (Trait trait : choice.getTraits()) {
                    setTraitModifier(sheet, trait, getTraitModifier(sheet, trait) + 1);
                    setTraitMarked(sheet, trait, true);
                    traitNames.add(trait.name());
                }
                advData.put("traits", traitNames);
                appliedChanges.add("Boosted " + traitNames.get(0) + " and " + traitNames.get(1) + " traits");
            }
            case GAIN_HP -> {
                sheet.setHitPointMax(sheet.getHitPointMax() + 1);
                appliedChanges.add("+1 hit point max");
            }
            case GAIN_STRESS -> {
                sheet.setStressMax(sheet.getStressMax() + 1);
                appliedChanges.add("+1 stress max");
            }
            case BOOST_EXPERIENCES -> {
                List<Long> expIds = new ArrayList<>(choice.getExperienceIds());
                if (Boolean.TRUE.equals(choice.getBoostNewExperience()) && newTierExperienceId != null) {
                    expIds.add(newTierExperienceId);
                }
                for (Long expId : expIds) {
                    Experience exp = sheet.getExperiences().stream()
                            .filter(e -> e.getId().equals(expId))
                            .findFirst()
                            .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + expId));
                    exp.setModifier(exp.getModifier() + 1);
                    experienceRepository.save(exp);
                }
                advData.put("experienceIds", expIds);
                advData.put("boostNewExperience", Boolean.TRUE.equals(choice.getBoostNewExperience()));
                appliedChanges.add("Boosted " + expIds.size() + " experience modifiers");
            }
            case GAIN_DOMAIN_CARD -> {
                DomainCard card = domainCardRepository.findById(choice.getDomainCardId())
                        .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + choice.getDomainCardId()));
                boolean equip = Boolean.TRUE.equals(choice.getEquipDomainCard());
                CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                        .characterSheet(sheet)
                        .domainCard(card)
                        .equipped(equip)
                        .build();
                characterSheetDomainCardRepository.save(csdc);
                advData.put("domainCardId", card.getId());
                advData.put("equipped", equip);
                appliedChanges.add("Gained domain card '" + card.getName() + "'");
            }
            case BOOST_EVASION -> {
                sheet.setEvasion(sheet.getEvasion() + 1);
                appliedChanges.add("+1 evasion");
            }
            case UPGRADE_SUBCLASS -> {
                SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId())
                        .orElseThrow(() -> new EntityNotFoundException("SubclassCard not found with id: " + choice.getSubclassCardId()));
                sheet.getSubclassCards().add(card);
                advData.put("subclassCardId", card.getId());
                appliedChanges.add("Upgraded subclass: " + card.getName());
            }
            case BOOST_PROFICIENCY -> {
                sheet.setProficiency(sheet.getProficiency() + 1);
                appliedChanges.add("+1 proficiency");
            }
            case UPGRADE_COMBO_DIE -> {
                DiceType storedDie = sheet.getComboDie();
                DiceType currentDie = storedDie != null ? storedDie : DiceType.D4;
                DiceType nextDie = DiceType.values()[currentDie.ordinal() + 1];
                advData.put("previousComboDie", storedDie != null ? storedDie.name() : null);
                sheet.setComboDie(nextDie);
                appliedChanges.add("Combo Die upgraded to " + nextDie.getCode());
            }
            case MULTICLASS -> {
                SubclassCard card = subclassCardRepository.findById(choice.getSubclassCardId())
                        .orElseThrow(() -> new EntityNotFoundException("SubclassCard not found with id: " + choice.getSubclassCardId()));
                sheet.getSubclassCards().add(card);
                advData.put("subclassCardId", card.getId());
                advData.put("multiclassDomainId", choice.getMulticlassDomainId());
                appliedChanges.add("Multiclassed into " + card.getName());
            }
            case FEATURE_DOMAIN_CARD -> {
                DomainCard card = domainCardRepository.findById(choice.getDomainCardId())
                        .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + choice.getDomainCardId()));
                boolean equip = Boolean.TRUE.equals(choice.getEquipDomainCard());
                CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                        .characterSheet(sheet)
                        .domainCard(card)
                        .equipped(equip)
                        .build();
                characterSheetDomainCardRepository.save(csdc);
                advData.put("domainCardId", card.getId());
                advData.put("equipped", equip);
                appliedChanges.add("Gained bonus domain card '" + card.getName() + "' from subclass feature");
            }
        }

        return advData;
    }

    /**
     * Grants each eligible companion its automatic tier-transition Experience.
     * <p>
     * Mirrors {@code ExperienceService.createExperience}'s existing companion branch --
     * {@code companion(companion)} set, {@code characterSheet} left null, per the
     * {@code chk_experience_single_owner} CHECK constraint -- rather than the char-level
     * {@code applyTierAchievements} path, which would violate it.
     * </p>
     *
     * @param request the level-up request, supplying each grant's description
     * @param eligibleCompanions companions eligible for a grant this level-up -- already narrowed
     *                            by the caller via {@link #companionExperienceEligibleCompanions}
     * @param appliedChanges the running human-readable summary of changes
     * @param auth the authentication object, used to attribute the new Experience
     * @return one log entry per grant, for {@code advancementData.companionExperiences}
     */
    private List<Map<String, Object>> applyCompanionExperienceGrants(LevelUpRequest request,
                                                                       List<Companion> eligibleCompanions,
                                                                       List<String> appliedChanges,
                                                                       Authentication auth) {
        List<Map<String, Object>> log = new ArrayList<>();
        if (request.getCompanionExperiences() == null || eligibleCompanions.isEmpty()) {
            return log;
        }
        com.aboff.core.security.CustomUserDetails userDetails =
                (com.aboff.core.security.CustomUserDetails) auth.getPrincipal();
        com.aboff.core.model.entity.User owner = userDetails.getUser();

        Map<Long, CompanionExperienceGrant> byCompanionId = request.getCompanionExperiences().stream()
                .collect(Collectors.toMap(CompanionExperienceGrant::getCompanionId, g -> g, (a, b) -> a));

        for (Companion companion : eligibleCompanions) {
            CompanionExperienceGrant grant = byCompanionId.get(companion.getId());
            if (grant == null) {
                continue;
            }
            Experience newExp = Experience.builder()
                    .companion(companion)
                    .createdBy(owner)
                    .description(grant.getDescription())
                    .modifier(2)
                    .build();
            Experience savedExp = experienceRepository.save(newExp);
            companion.getExperiences().add(savedExp);
            companionRepository.save(companion);

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("companionId", companion.getId());
            entry.put("experienceId", savedExp.getId());
            log.add(entry);
            appliedChanges.add("Companion '" + companion.getName() + "' gained new experience: '" + grant.getDescription() + "' (+2)");
        }
        return log;
    }

    /**
     * Associates {@code newCompanionId} with the Companion-granting subclass card taken this
     * level-up, either restoring a soft-deleted companion or adopting an already-active one
     * (created earlier via the manual companion-creation endpoint, per
     * {@link #validateNewCompanionId}'s {@code freshCase}) into the granting subclass.
     * <p>
     * {@code validateNewCompanionId} has already confirmed a granting card exists and the
     * companion is in a valid state for one of the two cases before this method runs. The prior
     * {@code origin}/{@code originSubclassCard} and whether this call restored a soft-deleted row
     * are recorded in the returned log entry so {@link #reverseCompanionChanges} can put the
     * companion back exactly where it was -- including <strong>not</strong> soft-deleting an
     * adopted companion that predates this level-up (see the companions reversibility fix design
     * notes: a player-authored companion must never become unreachable just because it was later
     * multiclassed into).
     * </p>
     *
     * @param sheet the character sheet
     * @param request the level-up request, supplying {@code newCompanionId}
     * @param appliedChanges the running human-readable summary of changes
     * @return the {@code advancementData.companionCreated} log entry
     */
    private Map<String, Object> applyCompanionCreationOrRestore(CharacterSheet sheet, LevelUpRequest request,
                                                                  List<String> appliedChanges) {
        SubclassCard grantingCard = findCompanionGrantingCard(request.getAdvancements());
        Companion companion = companionRepository.findById(request.getNewCompanionId())
                .orElseThrow(() -> new EntityNotFoundException("Companion not found with id: " + request.getNewCompanionId()));

        boolean wasRestore = companion.isDeleted();
        CompanionOrigin previousOrigin = companion.getOrigin();
        SubclassCard previousOriginSubclassCard = companion.getOriginSubclassCard();

        if (wasRestore) {
            companion.restore();
            appliedChanges.add("Restored companion '" + companion.getName() + "'");
        } else {
            appliedChanges.add("Companion '" + companion.getName() + "' granted by multiclassing into " + grantingCard.getName());
        }
        companion.setOrigin(CompanionOrigin.SUBCLASS_FEATURE);
        companion.setOriginSubclassCard(grantingCard);
        companionRepository.save(companion);

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("companionId", companion.getId());
        entry.put("originSubclassCardId", grantingCard.getId());
        entry.put("wasRestore", wasRestore);
        entry.put("previousOrigin", previousOrigin.name());
        entry.put("previousOriginSubclassCardId",
                previousOriginSubclassCard != null ? previousOriginSubclassCard.getId() : null);
        return entry;
    }

    /**
     * Applies each submitted companion Training pick.
     * <p>
     * {@code validateCompanionTrainingChoices} has already confirmed every pick is legal
     * against a shadow copy; this method performs the real mutation, one pick at a time,
     * re-reading the saved companion after each save to resolve the new row's generated id --
     * {@code companionRepository.save} on an already-managed companion merges the new child
     * rather than persisting the original in-memory reference in place, so the id must be read
     * back from the returned entity's collection rather than trusted on the local variable.
     * </p>
     *
     * @param choices this request's companion Training picks
     * @param eligibleCompanions companions eligible to receive picks this level-up
     * @param nextLevel the level the character is levelling up to, recorded as
     *                   {@code acquiredAtLevel}
     * @param appliedChanges the running human-readable summary of changes
     * @return one log entry per pick, for {@code advancementData.companionTrainings}
     */
    private List<Map<String, Object>> applyCompanionTrainings(List<CompanionTrainingChoice> choices,
                                                                List<Companion> eligibleCompanions,
                                                                int nextLevel, List<String> appliedChanges) {
        Map<Long, Companion> byId = new LinkedHashMap<>();
        for (Companion companion : eligibleCompanions) {
            byId.put(companion.getId(), companion);
        }

        List<Map<String, Object>> log = new ArrayList<>();
        for (CompanionTrainingChoice choice : choices) {
            Companion companion = byId.get(choice.getCompanionId());
            if (companion == null) {
                continue; // already rejected by validateCompanionTrainingChoices; defensive only
            }

            Experience targetExperience = null;
            if (choice.getOption() == CompanionTrainingOption.INTELLIGENT) {
                targetExperience = companion.getExperiences().stream()
                        .filter(e -> e.getId().equals(choice.getTargetExperienceId()))
                        .findFirst()
                        .orElseThrow(() -> new EntityNotFoundException("Experience not found on companion "
                                + companion.getId() + " with id: " + choice.getTargetExperienceId()));
                targetExperience.setModifier(targetExperience.getModifier() + 1);
                experienceRepository.save(targetExperience);
            }

            Set<Long> knownTrainingIds = companion.getTrainings().stream()
                    .map(CompanionTraining::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());

            CompanionTraining training = CompanionTraining.builder()
                    .companion(companion)
                    .option(choice.getOption())
                    .viciousAxis(choice.getViciousAxis())
                    .targetExperience(targetExperience)
                    .acquiredAtLevel(nextLevel)
                    .build();
            companion.getTrainings().add(training);
            Companion saved = companionRepository.save(companion);
            byId.put(saved.getId(), saved);

            CompanionTraining savedTraining = saved.getTrainings().stream()
                    .filter(t -> t.getId() != null && !knownTrainingIds.contains(t.getId()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Failed to resolve saved companion training id"));

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("companionId", saved.getId());
            entry.put("trainingId", savedTraining.getId());
            entry.put("option", choice.getOption().name());
            log.add(entry);
            appliedChanges.add("Companion '" + saved.getName() + "' trained: " + choice.getOption());
        }
        return log;
    }

    /**
     * Processes domain card trades.
     */
    private List<Map<String, Object>> processTrades(CharacterSheet sheet, List<DomainCardTradeRequest> trades,
                                                     List<String> appliedChanges) {
        List<Map<String, Object>> tradesData = new ArrayList<>();

        for (DomainCardTradeRequest trade : trades) {
            Map<String, Object> tradeData = new LinkedHashMap<>();

            // Record which traded-out cards were equipped for undo
            List<Long> outEquipped = new ArrayList<>();
            for (Long outId : trade.getTradeOutCardIds()) {
                CharacterSheetDomainCard csdc = characterSheetDomainCardRepository
                        .findByCharacterSheetIdAndDomainCardId(sheet.getId(), outId)
                        .orElseThrow(() -> new EntityNotFoundException("Domain card association not found for trade"));
                if (Boolean.TRUE.equals(csdc.getEquipped())) {
                    outEquipped.add(outId);
                }
                characterSheetDomainCardRepository.delete(csdc);
            }

            Set<Long> equipSet = trade.getEquipTradedInCardIds() != null ?
                    new HashSet<>(trade.getEquipTradedInCardIds()) : Set.of();

            for (Long inId : trade.getTradeInCardIds()) {
                DomainCard card = domainCardRepository.findById(inId)
                        .orElseThrow(() -> new EntityNotFoundException("DomainCard not found with id: " + inId));
                CharacterSheetDomainCard csdc = CharacterSheetDomainCard.builder()
                        .characterSheet(sheet)
                        .domainCard(card)
                        .equipped(equipSet.contains(inId))
                        .build();
                characterSheetDomainCardRepository.save(csdc);
            }

            tradeData.put("outIds", trade.getTradeOutCardIds());
            tradeData.put("inIds", trade.getTradeInCardIds());
            tradeData.put("outEquipped", outEquipped);
            tradeData.put("inEquipped", trade.getEquipTradedInCardIds() != null ? trade.getEquipTradedInCardIds() : List.of());
            tradesData.add(tradeData);
            appliedChanges.add("Traded " + trade.getTradeOutCardIds().size() + " domain cards");
        }

        return tradesData;
    }

    /**
     * Equips the given owned cards in order, leaving a card in the vault once the maximum number is
     * equipped. The player may have filled the slots by hand since the level-up being undone.
     */
    private void equipWhileRoom(CharacterSheet sheet, List<Long> cardIds) {
        for (Long cardId : cardIds) {
            long equippedCount = sheet.getCharacterSheetDomainCards().stream()
                    .filter(csdc -> Boolean.TRUE.equals(csdc.getEquipped()))
                    .count();
            if (equippedCount >= MAX_EQUIPPED_DOMAIN_CARDS) {
                return;
            }
            sheet.getCharacterSheetDomainCards().stream()
                    .filter(csdc -> csdc.getDomainCard().getId().equals(cardId))
                    .findFirst()
                    .ifPresent(csdc -> csdc.setEquipped(true));
        }
    }

    /**
     * Reverses a single advancement during undo.
     */
    @SuppressWarnings("unchecked")
    private void reverseAdvancement(CharacterSheet sheet, Map<String, Object> adv,
                                     Map<String, Object> previousValues) {
        String typeStr = (String) adv.get("type");
        AdvancementType type = AdvancementType.valueOf(typeStr);

        Map<String, Integer> prevTraitModifiers = previousValues != null ?
                (Map<String, Integer>) previousValues.get("traitModifiers") : null;

        switch (type) {
            case BOOST_TRAITS -> {
                List<String> traits = (List<String>) adv.get("traits");
                if (traits != null && prevTraitModifiers != null) {
                    for (String traitName : traits) {
                        Trait trait = Trait.valueOf(traitName);
                        Integer prevValue = prevTraitModifiers.get(traitName);
                        if (prevValue != null) {
                            setTraitModifier(sheet, trait, prevValue);
                        }
                        setTraitMarked(sheet, trait, false);
                    }
                }
            }
            case GAIN_HP -> {
                sheet.setHitPointMax(sheet.getHitPointMax() - 1);
                sheet.setHitPointMarked(Math.min(sheet.getHitPointMarked(), sheet.getHitPointMax()));
            }
            case GAIN_STRESS -> {
                sheet.setStressMax(sheet.getStressMax() - 1);
                sheet.setStressMarked(Math.min(sheet.getStressMarked(), sheet.getStressMax()));
            }
            case BOOST_EXPERIENCES -> {
                Map<String, Integer> prevExpModifiers = previousValues != null ?
                        (Map<String, Integer>) previousValues.get("experienceModifiers") : null;
                List<Number> expIds = (List<Number>) adv.get("experienceIds");
                if (expIds != null && prevExpModifiers != null) {
                    for (Number expId : expIds) {
                        String expIdStr = String.valueOf(expId.longValue());
                        Integer prevMod = prevExpModifiers.get(expIdStr);
                        if (prevMod != null) {
                            experienceRepository.findById(expId.longValue()).ifPresent(exp -> {
                                exp.setModifier(prevMod);
                                experienceRepository.save(exp);
                            });
                        }
                    }
                }
            }
            case GAIN_DOMAIN_CARD, FEATURE_DOMAIN_CARD -> {
                Long domainCardId = toLong(adv.get("domainCardId"));
                if (domainCardId != null) {
                    sheet.getCharacterSheetDomainCards()
                            .removeIf(csdc -> csdc.getDomainCard().getId().equals(domainCardId));
                }
            }
            case BOOST_EVASION -> sheet.setEvasion(sheet.getEvasion() - 1);
            case UPGRADE_SUBCLASS -> {
                Long subclassCardId = toLong(adv.get("subclassCardId"));
                if (subclassCardId != null) {
                    sheet.getSubclassCards().removeIf(sc -> sc.getId().equals(subclassCardId));
                }
            }
            case MULTICLASS -> {
                // The whole class goes, in case its subclass was swapped by hand since, unless it now
                // counts as the character's original class.
                Long subclassCardId = toLong(adv.get("subclassCardId"));
                if (subclassCardId != null) {
                    Long classId = classIdsByCardId(List.of(subclassCardId), sheet).get(subclassCardId);
                    List<CharacterAdvancementLog> logs = characterAdvancementLogRepository
                            .findByCharacterSheetIdOrderByToLevelAscIdAsc(sheet.getId());
                    if (classId != null && latestMulticlassByClassId(logs, sheet).containsKey(classId)) {
                        sheet.getSubclassCards().removeIf(sc -> classId.equals(DomainAccess.classIdOf(sc)));
                    }
                }
            }
            case BOOST_PROFICIENCY -> sheet.setProficiency(sheet.getProficiency() - 1);
            case UPGRADE_COMBO_DIE -> {
                Object previous = adv.get("previousComboDie");
                sheet.setComboDie(previous != null ? DiceType.valueOf((String) previous) : null);
            }
        }
    }

    /**
     * Reverses tier achievements during undo.
     */
    @SuppressWarnings("unchecked")
    private void reverseTierAchievements(CharacterSheet sheet, Map<String, Object> tierAchievements) {
        // Delete created experience
        Object expIdObj = tierAchievements.get("experienceCreatedId");
        if (expIdObj != null) {
            Long expId = toLong(expIdObj);
            sheet.getExperiences().removeIf(e -> e.getId().equals(expId));
            experienceRepository.deleteById(expId);
        }

        // Decrement proficiency
        if (Boolean.TRUE.equals(tierAchievements.get("proficiencyIncremented"))) {
            sheet.setProficiency(sheet.getProficiency() - 1);
        }

        // Restore trait marks
        if (Boolean.TRUE.equals(tierAchievements.get("traitsCleared"))) {
            Map<String, Boolean> prevMarks = (Map<String, Boolean>) tierAchievements.get("previousTraitMarks");
            if (prevMarks != null) {
                for (Trait trait : Trait.values()) {
                    Boolean wasMarked = prevMarks.get(trait.name());
                    if (wasMarked != null) {
                        setTraitMarked(sheet, trait, wasMarked);
                    }
                }
            }
        }
    }

    /**
     * Reverses every companion change made by the level-up being undone.
     * <p>
     * Deliberately its own top-level step, called directly from {@link #undoLevelUp} -- companion
     * state lives in its own {@code advancementData} keys ({@code companionTrainings},
     * {@code companionExperiences}, {@code companionCreated}), not inside a per-advancement
     * {@code type}, so it does not belong in {@link #reverseAdvancement}'s switch (which has no
     * {@code default} case and would silently no-op an unhandled entry).
     * </p>
     * <p>
     * Every step tolerates a missing companion or row (already hard-deleted, e.g. by a cascaded
     * character sheet deletion, or already removed via the manual training endpoints) -- a
     * missing {@link java.util.Optional} or a no-op {@code removeIf} is never an error here.
     * </p>
     *
     * @param sheet the character sheet the level-up being undone belongs to, used only to clamp
     *              {@code hopeMarked} against the post-reversal companion-granted Hope slots
     * @param data the deserialized {@code advancementData} for the log entry being undone
     * @param previousValues the log entry's {@code previousValues} block, may be null
     */
    @SuppressWarnings("unchecked")
    private void reverseCompanionChanges(CharacterSheet sheet, Map<String, Object> data, Map<String, Object> previousValues) {
        Map<Long, Companion> touched = new LinkedHashMap<>();

        // Delete Training rows -- mutate through the parent collection only, never
        // companionTrainingRepository.delete(), which would be resurrected by the next cascade
        // save of an already-loaded parent (core/docs/agent-plans/2026-03-15-leveldown-domain-card-fix-design.md).
        List<Map<String, Object>> companionTrainings = (List<Map<String, Object>>) data.get("companionTrainings");
        if (companionTrainings != null) {
            for (Map<String, Object> entry : companionTrainings) {
                Long companionId = toLong(entry.get("companionId"));
                Long trainingId = toLong(entry.get("trainingId"));
                companionRepository.findById(companionId).ifPresent(companion -> {
                    companion.getTrainings().removeIf(t -> t.getId().equals(trainingId));
                    touched.put(companion.getId(), companion);
                });
            }
        }

        // Delete companion-granted Experiences from that tier transition.
        List<Map<String, Object>> companionExperiences = (List<Map<String, Object>>) data.get("companionExperiences");
        if (companionExperiences != null) {
            for (Map<String, Object> entry : companionExperiences) {
                Long companionId = toLong(entry.get("companionId"));
                Long experienceId = toLong(entry.get("experienceId"));
                companionRepository.findById(companionId).ifPresent(companion -> {
                    companion.getExperiences().removeIf(e -> e.getId().equals(experienceId));
                    touched.put(companion.getId(), companion);
                });
            }
        }

        // Restore INTELLIGENT-boosted Experience modifiers -- the map itself is the single
        // source of truth for which experiences to restore, no cross-referencing the training
        // entries above needed.
        Map<String, Integer> prevCompanionExpModifiers = previousValues != null ?
                (Map<String, Integer>) previousValues.get("companionExperienceModifiers") : null;
        if (prevCompanionExpModifiers != null) {
            for (Map.Entry<String, Integer> restore : prevCompanionExpModifiers.entrySet()) {
                experienceRepository.findById(Long.valueOf(restore.getKey())).ifPresent(exp -> {
                    exp.setModifier(restore.getValue());
                    experienceRepository.save(exp);
                });
            }
        }

        // Undo whatever applyCompanionCreationOrRestore did: put origin/originSubclassCard back
        // to their pre-level-up values, and only soft-delete the companion if this level-up is
        // what restored it from an archive -- a companion that was already active (adopted from
        // a manual creation) must stay active, or it becomes unreachable (no restore endpoint
        // exists for a MANUAL-origin companion; only findActiveCompanionOrThrow-gated endpoints).
        Map<String, Object> companionCreated = (Map<String, Object>) data.get("companionCreated");
        if (companionCreated != null) {
            Long companionId = toLong(companionCreated.get("companionId"));
            companionRepository.findById(companionId).ifPresent(companion -> {
                Object prevOriginObj = companionCreated.get("previousOrigin");
                if (prevOriginObj != null) {
                    companion.setOrigin(CompanionOrigin.valueOf((String) prevOriginObj));
                }
                Long previousOriginSubclassCardId = toLong(companionCreated.get("previousOriginSubclassCardId"));
                companion.setOriginSubclassCard(previousOriginSubclassCardId != null
                        ? subclassCardRepository.findById(previousOriginSubclassCardId).orElse(null)
                        : null);

                boolean wasRestore = Boolean.TRUE.equals(companionCreated.get("wasRestore"));
                if (wasRestore) {
                    companion.softDelete();
                }
                companionRepository.save(companion);
                touched.put(companion.getId(), companion);
            });
        }

        // Clamp stressMarked against the (possibly shrunk) derived stress max for every
        // companion whose Training was reversed -- same Math.min precedent as
        // reverseAdvancement's GAIN_HP/GAIN_STRESS cases.
        for (Companion companion : touched.values()) {
            companion.setStressMarked(Math.min(companion.getStressMarked(), CompanionDerivationService.stressMax(companion)));
            companionRepository.save(companion);
        }

        // Clamp hopeMarked against the (possibly shrunk) total Hope capacity -- a reversed
        // LIGHT_IN_THE_DARK Training or a companion that was re-archived above can shrink it.
        // Re-fetches the sheet's active companions rather than reusing `touched`, since
        // `touched` only holds companions with a Training/Experience/origin change, and the
        // capacity calculation needs every active companion's current state either way.
        List<Companion> activeCompanions = companionRepository.findActiveByCharacterSheetId(sheet.getId());
        CompanionDerivationService.clampHopeMarked(sheet, activeCompanions);
    }

    /**
     * Safely converts an Object to int.
     */
    private int toInt(Object obj) {
        if (obj instanceof Number n) return n.intValue();
        return Integer.parseInt(obj.toString());
    }

    /**
     * Safely converts an Object to Long.
     */
    private Long toLong(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Number n) return n.longValue();
        return Long.parseLong(obj.toString());
    }
}
