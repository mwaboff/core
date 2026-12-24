package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.dh.ImprovisedTierStatistics;
import com.aboff.core.model.dto.dh.request.CreateEncounterRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRequest;
import com.aboff.core.model.dto.dh.response.AdversaryResponse;
import com.aboff.core.model.dto.dh.response.CampaignResponse;
import com.aboff.core.model.dto.dh.response.EncounterResponse;
import com.aboff.core.model.dto.dh.response.EnvironmentResponse;
import com.aboff.core.model.dto.response.PagedResponse;
import com.aboff.core.model.dto.response.UserResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.entity.dh.Environment;
import com.aboff.core.model.enums.AdversaryType;
import com.aboff.core.model.enums.EncounterRunStatus;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.EncounterAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.repository.dh.EnvironmentRepository;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.aboff.core.event.EntityChangeEvent;
import com.aboff.core.util.ContentRedaction;
import com.aboff.core.util.ExpandUtil;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.ApplicationEventPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service for managing Encounter entities.
 * <p>
 * Handles business logic for CRUD operations, pagination, soft deletion,
 * relationship expansion, and permission validation.
 * </p>
 * <p>
 * Permission model:
 * </p>
 * <ul>
 *   <li>Official encounters: Only OWNER role can modify</li>
 *   <li>Non-official encounters: Creator OR MODERATOR+ can modify</li>
 *   <li>Attaching a campaign: only its game masters, see {@link CampaignService#hasGameMasterAccess}</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EncounterService {

    private final EncounterRepository encounterRepository;
    private final EncounterAdversaryRepository encounterAdversaryRepository;
    private final AdversaryRepository adversaryRepository;
    private final AdversaryService adversaryService;
    private final CampaignRepository campaignRepository;
    private final CampaignService campaignService;
    private final EnvironmentRepository environmentRepository;
    private final EnvironmentService environmentService;
    private final EncounterRunRepository encounterRunRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogger auditLogger;
    private final ContentAccessService contentAccessService;

    /**
     * Retrieves a paginated list of encounters accessible to the authenticated user.
     * <p>
     * When {@code creatorId} is supplied, results are narrowed to that creator's encounters --
     * but the existing official/public/own visibility rules still apply on top of it. Filtering
     * to another user's ID returns only that user's official or public encounters, never their
     * private ones; it cannot be used to see encounters the caller couldn't otherwise view.
     * </p>
     *
     * @param page Zero-based page number
     * @param size Number of items per page
     * @param includeDeleted Whether to include soft-deleted encounters (ADMIN+ only)
     * @param creatorId Optional filter for the encounter's creator; narrows visibility, never widens it
     * @param campaignId Optional filter for campaign ID
     * @param tier Optional filter for tier (1-4)
     * @param isOfficial Optional filter for official status
     * @param name Optional filter for name (partial match)
     * @param expand Comma-separated list of relationships to expand
     * @param auth Authentication context
     * @return Paginated response containing encounters
     */
    @Transactional(readOnly = true)
    public PagedResponse<EncounterResponse> getAllEncounters(
            int page,
            int size,
            boolean includeDeleted,
            Long creatorId,
            Long campaignId,
            Integer tier,
            Boolean isOfficial,
            String name,
            String expand,
            Authentication auth) {

        size = Math.min(size, 100);
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").ascending());
        Page<Encounter> encounterPage;

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (contentAccessService.resolveIncludeDeleted(includeDeleted)) {
            encounterPage = encounterRepository.findAllWithFilters(
                    creatorId, campaignId, tier, isOfficial, name, true, pageable);
        } else {
            encounterPage = encounterRepository.findAccessibleWithFilters(
                    user.getId(), creatorId, campaignId, tier, isOfficial, name,
                    contentAccessService.includeNonSrd(), pageable);
        }

        Set<String> expandSet = ExpandUtil.parseExpand(expand);

        return PagedResponse.<EncounterResponse>builder()
                .content(encounterPage.getContent().stream()
                        .map(encounter -> toResponse(encounter, expandSet))
                        .toList())
                .totalElements(encounterPage.getTotalElements())
                .totalPages(encounterPage.getTotalPages())
                .currentPage(encounterPage.getNumber())
                .pageSize(encounterPage.getSize())
                .build();
    }

    /**
     * Retrieves a single encounter by ID.
     *
     * @param id The encounter ID
     * @param expand Comma-separated list of relationships to expand
     * @param auth Authentication context
     * @return EncounterResponse containing the encounter details
     * @throws EntityNotFoundException if the encounter is not found or not accessible
     */
    @Transactional(readOnly = true)
    public EncounterResponse getEncounterById(Long id, String expand, Authentication auth) {
        Encounter encounter = encounterRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + id));

        validateViewPermission(encounter, auth);

        Set<String> expandSet = ExpandUtil.parseExpand(expand);
        return toResponse(encounter, expandSet);
    }

    /**
     * Creates a new encounter.
     *
     * @param request The creation request containing encounter details
     * @param auth Authentication context
     * @return EncounterResponse containing the created encounter
     * @throws EntityNotFoundException if referenced entities are not found
     * @throws InsufficientPermissionsException if the user is not a game master of the campaign
     */
    @Transactional
    public EncounterResponse createEncounter(CreateEncounterRequest request, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User creator = userDetails.getUser();

        Encounter encounter = Encounter.builder()
                .name(request.getName())
                .description(request.getDescription())
                .tier(request.getTier())
                .createdBy(creator)
                .isOfficial(false)
                .srd(contentAccessService.resolveSrd(creator, request.getSrd()))
                .isPublic(request.getIsPublic() != null ? request.getIsPublic() : false)
                .partySize(request.getPartySize())
                .adjustmentEasier(nullToFalse(request.getAdjustmentEasier()))
                .adjustmentBonusDamage(nullToFalse(request.getAdjustmentBonusDamage()))
                .adjustmentLowerTier(nullToFalse(request.getAdjustmentLowerTier()))
                .adjustmentHarder(nullToFalse(request.getAdjustmentHarder()))
                .encounterAdversaries(new ArrayList<>())
                .build();

        // Set optional campaign
        if (request.getCampaignId() != null) {
            encounter.setCampaign(findCampaignToAttach(request.getCampaignId(), auth));
        }

        // Set optional environment
        if (request.getEnvironmentId() != null) {
            encounter.setEnvironment(findViewableEnvironment(request.getEnvironmentId(), auth));
        }

        // Add adversaries if provided (richer `adversaries` entries preferred; falls back to
        // the deprecated bare `adversaryIds` list for backward compatibility)
        replaceAdversaries(encounter,
                resolveAdversaryEntries(request.getAdversaries(), request.getAdversaryIds()), auth);

        Encounter savedEncounter = encounterRepository.save(encounter);
        eventPublisher.publishEvent(new EntityChangeEvent(this, savedEncounter, EntityChangeEvent.ChangeType.CREATED));
        auditLogger.log(AuditAction.ENCOUNTER_CREATED, AuditContext.forUser(auth).build(),
                "\"" + savedEncounter.getName() + "\" (encounter_id: " + savedEncounter.getId() + ")");

        return toResponse(savedEncounter, Set.of());
    }

    /**
     * Updates an existing encounter.
     *
     * @param id The encounter ID to update
     * @param request The update request containing new encounter details
     * @param auth Authentication context
     * @return EncounterResponse containing the updated encounter
     * @throws EntityNotFoundException if the encounter or referenced entities are not found
     * @throws InsufficientPermissionsException if user lacks permission to modify
     */
    @Transactional
    public EncounterResponse updateEncounter(Long id, UpdateEncounterRequest request, Authentication auth) {
        // Locked, so that two saves of one encounter don't both replace the same adversaries
        Encounter encounter = encounterRepository.findActiveByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + id));

        validateModifyPermission(encounter, auth);

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        // Partial updates - only update non-null fields
        if (request.getName() != null) {
            encounter.setName(request.getName());
        }
        // An empty description over none is no change
        if (request.getDescription() != null
                && !request.getDescription().equals(Objects.toString(encounter.getDescription(), ""))) {
            encounter.setDescription(request.getDescription());
        }
        if (request.getTier() != null) {
            encounter.setTier(request.getTier());
        }
        if (request.getSrd() != null) {
            encounter.setSrd(contentAccessService.resolveSrd(user, request.getSrd()));
        }
        if (request.getIsPublic() != null) {
            encounter.setIsPublic(request.getIsPublic());
        }
        if (request.getPartySize() != null) {
            encounter.setPartySize(request.getPartySize());
        }
        if (request.getAdjustmentEasier() != null) {
            encounter.setAdjustmentEasier(request.getAdjustmentEasier());
        }
        if (request.getAdjustmentBonusDamage() != null) {
            encounter.setAdjustmentBonusDamage(request.getAdjustmentBonusDamage());
        }
        if (request.getAdjustmentLowerTier() != null) {
            encounter.setAdjustmentLowerTier(request.getAdjustmentLowerTier());
        }
        if (request.getAdjustmentHarder() != null) {
            encounter.setAdjustmentHarder(request.getAdjustmentHarder());
        }

        // Clear flags win over IDs: a null ID only means "leave unchanged"
        if (Boolean.TRUE.equals(request.getClearCampaign())) {
            encounter.setCampaign(null);
        } else if (request.getCampaignId() != null) {
            encounter.setCampaign(findCampaignToAttach(request.getCampaignId(), auth));
        }
        if (Boolean.TRUE.equals(request.getClearEnvironment())) {
            encounter.setEnvironment(null);
        } else if (request.getEnvironmentId() != null && !isEnvironmentOf(encounter, request.getEnvironmentId())) {
            encounter.setEnvironment(findViewableEnvironment(request.getEnvironmentId(), auth));
        }

        // Replace adversaries if provided (richer `adversaries` entries preferred; falls back
        // to the deprecated bare `adversaryIds` list for backward compatibility)
        List<CreateEncounterRequest.AdversaryEntry> entries = resolveAdversaryEntries(
                request.getAdversaries(), request.getAdversaryIds());
        if ((request.getAdversaries() != null || request.getAdversaryIds() != null)
                && !entries.equals(toAdversaryEntries(encounter))) {
            replaceAdversaries(encounter, entries, auth);
            encounter.touch();
        }

        // Flushed, so that the response carries the new lastModifiedAt
        Encounter updatedEncounter = encounterRepository.saveAndFlush(encounter);
        eventPublisher.publishEvent(new EntityChangeEvent(this, updatedEncounter, EntityChangeEvent.ChangeType.UPDATED));
        auditLogger.log(AuditAction.ENCOUNTER_UPDATED, AuditContext.forUser(auth).build(),
                "encounter_id: " + updatedEncounter.getId());

        return toResponse(updatedEncounter, Set.of());
    }

    /**
     * Soft deletes an encounter.
     * <p>
     * Also hard-deletes any of the encounter's {@link EncounterRunStatus#ACTIVE} runs in the same
     * transaction. Without this, a run stays fully playable (its PATCH/complete/discard endpoints
     * only check run access, never the source encounter's {@code deletedAt}) against an encounter
     * that no longer appears anywhere in the UI -- an orphaned, unreachable-except-by-URL live
     * fight. {@code COMPLETED} runs are left alone: they're historical record of a finished fight,
     * not resumable state, so they aren't orphaned in the same sense.
     * </p>
     * <p>
     * This discard is a hard delete, like all of {@link EncounterRun}'s deletions -- it has no
     * {@code deletedAt} to reverse. {@link #restoreEncounter} brings the encounter itself back,
     * but never these runs; there is nothing left to restore them from.
     * </p>
     *
     * @param id The encounter ID to delete
     * @param auth Authentication context
     * @throws EntityNotFoundException if the encounter is not found
     * @throws InsufficientPermissionsException if user lacks permission to delete
     */
    @Transactional
    public void deleteEncounter(Long id, Authentication auth) {
        // Locked, so that no run of this encounter is started or changed while its runs are discarded.
        Encounter encounter = encounterRepository.findActiveByIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + id));

        validateModifyPermission(encounter, auth);

        encounter.softDelete();
        encounterRepository.save(encounter);

        List<EncounterRun> activeRuns = encounterRunRepository.findByEncounter_IdAndStatus(id, EncounterRunStatus.ACTIVE);
        if (!activeRuns.isEmpty()) {
            encounterRunRepository.deleteAll(activeRuns);
            log.info("Discarded {} active run(s) for deleted encounter_id: {}", activeRuns.size(), id);
        }

        eventPublisher.publishEvent(new EntityChangeEvent(this, encounter, EntityChangeEvent.ChangeType.SOFT_DELETED));
        auditLogger.log(AuditAction.ENCOUNTER_DELETED, AuditContext.forUser(auth).build(),
                "encounter_id: " + id);
    }

    /**
     * Restores a soft-deleted encounter.
     * Only ADMIN or OWNER can restore encounters.
     * <p>
     * Does <b>not</b> restore any {@link EncounterRunStatus#ACTIVE} runs {@link #deleteEncounter}
     * discarded when the encounter was deleted -- those were hard-deleted, not soft-deleted, so
     * there is no record left to bring back. An admin restoring an encounter gets the encounter
     * back, not the live fight that was running against it.
     * </p>
     *
     * @param id The encounter ID to restore
     * @param auth Authentication context
     * @return EncounterResponse containing the restored encounter
     * @throws EntityNotFoundException if the encounter is not found
     * @throws IllegalStateException if the encounter is not deleted
     * @throws InsufficientPermissionsException if user lacks ADMIN+ role
     */
    @Transactional
    public EncounterResponse restoreEncounter(Long id, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (!roleHierarchyService.hasRoleOrHigher(user, Role.ADMIN)) {
            throw new InsufficientPermissionsException("Only admins can restore encounters");
        }

        Encounter encounter = encounterRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + id));

        if (!encounter.isDeleted()) {
            throw new IllegalStateException("Encounter with id " + id + " is not deleted");
        }

        encounter.restore();
        Encounter restoredEncounter = encounterRepository.save(encounter);
        eventPublisher.publishEvent(new EntityChangeEvent(this, restoredEncounter, EntityChangeEvent.ChangeType.RESTORED));
        auditLogger.log(AuditAction.ENCOUNTER_RESTORED, AuditContext.forUser(auth).build(),
                "encounter_id: " + id);

        return toResponse(restoredEncounter, Set.of());
    }

    /**
     * Creates a copy of an existing encounter for the authenticated user.
     *
     * @param id The ID of the encounter to copy
     * @param auth Authentication context
     * @return EncounterResponse containing the new copy
     * @throws EntityNotFoundException if the original encounter is not found
     */
    @Transactional
    public EncounterResponse copyEncounter(Long id, Authentication auth) {
        Encounter original = encounterRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + id));

        validateViewPermission(original, auth);

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User creator = userDetails.getUser();

        Encounter copy = Encounter.builder()
                .name(original.getName() + " (Copy)")
                .description(original.getDescription())
                .tier(original.getTier())
                .createdBy(creator)
                .originalEncounter(original)
                .isOfficial(false)
                .isPublic(false)
                .campaign(null) // Don't copy campaign association
                .environment(original.getEnvironment())
                .partySize(original.getPartySize())
                .adjustmentEasier(original.getAdjustmentEasier())
                .adjustmentBonusDamage(original.getAdjustmentBonusDamage())
                .adjustmentLowerTier(original.getAdjustmentLowerTier())
                .adjustmentHarder(original.getAdjustmentHarder())
                .encounterAdversaries(new ArrayList<>())
                .build();

        // Copy adversaries
        for (EncounterAdversary originalEA : original.getEncounterAdversaries()) {
            EncounterAdversary copyEA = EncounterAdversary.builder()
                    .encounter(copy)
                    .adversary(originalEA.getAdversary())
                    .label(originalEA.getLabel())
                    .tierOverride(originalEA.getTierOverride())
                    .displayOrder(originalEA.getDisplayOrder())
                    .build();
            copy.getEncounterAdversaries().add(copyEA);
        }

        Encounter savedCopy = encounterRepository.save(copy);
        eventPublisher.publishEvent(new EntityChangeEvent(this, savedCopy, EntityChangeEvent.ChangeType.CREATED));
        auditLogger.log(AuditAction.ENCOUNTER_COPIED, AuditContext.forUser(auth).build(),
                "encounter_id: " + id + " → copy_id: " + savedCopy.getId());

        return toResponse(savedCopy, Set.of());
    }

    /**
     * Adds an adversary instance to an encounter.
     *
     * @param encounterId The encounter ID
     * @param adversaryId The adversary ID to add
     * @param auth Authentication context
     * @return EncounterResponse containing the updated encounter
     * @throws EntityNotFoundException if the encounter or adversary is not found, or the caller
     *                                 cannot view the adversary
     */
    @Transactional
    public EncounterResponse addAdversaryToEncounter(Long encounterId, Long adversaryId, Authentication auth) {
        Encounter encounter = encounterRepository.findActiveByIdForUpdate(encounterId)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + encounterId));

        validateModifyPermission(encounter, auth);

        Adversary adversary = findViewableAdversary(adversaryId, auth);

        EncounterAdversary encounterAdversary = EncounterAdversary.builder()
                .encounter(encounter)
                .adversary(adversary)
                .displayOrder(nextDisplayOrder(encounter))
                .build();
        encounter.getEncounterAdversaries().add(encounterAdversary);
        encounter.touch();
        encounterRepository.saveAndFlush(encounter);
        auditLogger.log(AuditAction.ENCOUNTER_ADVERSARY_ADDED, AuditContext.forUser(auth).build(),
                "adversary_id: " + adversaryId + " → encounter_id: " + encounterId);

        return toResponse(encounter, Set.of());
    }

    /**
     * Removes an adversary instance from an encounter.
     *
     * @param encounterId The encounter ID
     * @param encounterAdversaryId The encounter adversary ID to remove
     * @param auth Authentication context
     * @return EncounterResponse containing the updated encounter
     */
    @Transactional
    public EncounterResponse removeAdversaryFromEncounter(Long encounterId, Long encounterAdversaryId, Authentication auth) {
        Encounter encounter = encounterRepository.findActiveByIdForUpdate(encounterId)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + encounterId));

        validateModifyPermission(encounter, auth);

        EncounterAdversary encounterAdversary = encounterAdversaryRepository.findById(encounterAdversaryId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Encounter adversary not found with id: " + encounterAdversaryId));

        if (!encounterAdversary.getEncounter().getId().equals(encounterId)) {
            throw new IllegalArgumentException(
                    "Encounter adversary " + encounterAdversaryId + " does not belong to encounter " + encounterId);
        }

        encounter.getEncounterAdversaries().remove(encounterAdversary);
        encounterAdversaryRepository.delete(encounterAdversary);
        encounter.touch();
        auditLogger.log(AuditAction.ENCOUNTER_ADVERSARY_REMOVED, AuditContext.forUser(auth).build(),
                "encounter_adversary_id: " + encounterAdversaryId + " → encounter_id: " + encounterId);

        return toResponse(encounter, Set.of());
    }

    /**
     * Validates that the authenticated user has permission to modify the encounter.
     * <ul>
     *   <li>Official encounters: Only OWNER role can modify</li>
     *   <li>Non-official encounters: Creator OR MODERATOR+ can modify</li>
     * </ul>
     *
     * @param encounter The encounter being modified
     * @param auth Authentication context
     * @throws InsufficientPermissionsException if user lacks permission
     */
    private void validateModifyPermission(Encounter encounter, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (encounter.getIsOfficial()) {
            // Official encounters: Only OWNER can modify
            if (user.getRole() != Role.OWNER) {
                throw new InsufficientPermissionsException(
                        "Only owners can modify official encounters");
            }
        } else {
            // Non-official: Creator OR Moderator+ can modify
            boolean isCreator = encounter.getCreatedBy().getId().equals(user.getId());
            boolean isModeratorPlus = roleHierarchyService.hasRoleOrHigher(user, Role.MODERATOR);

            if (!isCreator && !isModeratorPlus) {
                throw new InsufficientPermissionsException(
                        "You do not have permission to modify this encounter");
            }
        }
    }

    /**
     * Validates that the authenticated user has permission to view the encounter.
     * Private non-official encounters are only visible to creator and moderators+.
     * <p>
     * Package-private rather than private: {@code EncounterRunService} delegates here to decide
     * whether a user may start a run from an encounter, so "can view this encounter" cannot
     * drift between the two services.
     * </p>
     *
     * @param encounter The encounter being viewed
     * @param auth Authentication context
     * @throws EntityNotFoundException if user cannot view the encounter
     */
    void validateViewPermission(Encounter encounter, Authentication auth) {
        if (encounter.getIsOfficial() || encounter.getIsPublic()) {
            return; // Anyone can view official or public encounters
        }

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        boolean isCreator = encounter.getCreatedBy().getId().equals(user.getId());
        boolean isModeratorPlus = roleHierarchyService.hasRoleOrHigher(user, Role.MODERATOR);

        if (!isCreator && !isModeratorPlus) {
            throw new EntityNotFoundException("Encounter not found with id: " + encounter.getId());
        }
    }

    /**
     * Converts an Encounter entity to EncounterResponse DTO.
     */
    private EncounterResponse toResponse(Encounter encounter, Set<String> expand) {
        // Encounters are user-authored GM content that embed official adversaries/environment;
        // an encounter itself is only gated when it is BOTH official and non-SRD -- never for a
        // user's own custom encounter (isOfficial is always false for those). The embedded
        // adversaries/environment redact independently, below, regardless of this check.
        if (!contentAccessService.mayView(encounter.getIsOfficial(), encounter.getSrd())) {
            return ContentRedaction.stub(EncounterResponse::new, encounter.getId(), null);
        }

        List<AdversaryType> roster = toAdversaryTypes(encounter);
        BattlePointCalculator.Adjustments adjustments = toAdjustments(encounter).forRoster(roster);

        EncounterResponse.EncounterResponseBuilder builder = EncounterResponse.builder()
                .id(encounter.getId())
                .name(encounter.getName())
                .description(encounter.getDescription())
                .tier(encounter.getTier())
                .isOfficial(encounter.getIsOfficial())
                .srd(encounter.getSrd())
                .isPublic(encounter.getIsPublic())
                .creatorId(encounter.getCreatedBy().getId())
                .partySize(encounter.getPartySize())
                .adjustmentEasier(encounter.getAdjustmentEasier())
                .adjustmentTwoPlusSolos(adjustments.twoPlusSolos())
                .adjustmentBonusDamage(encounter.getAdjustmentBonusDamage())
                .adjustmentLowerTier(encounter.getAdjustmentLowerTier())
                .adjustmentNoElites(adjustments.noElites())
                .adjustmentHarder(encounter.getAdjustmentHarder())
                .suggestedBattlePoints(BattlePointCalculator.suggestedBudget(encounter.getPartySize(), adjustments))
                .spentBattlePoints(BattlePointCalculator.spentPoints(roster, encounter.getPartySize()))
                .createdAt(encounter.getCreatedAt())
                .lastModifiedAt(encounter.getLastModifiedAt())
                .deletedAt(encounter.getDeletedAt());

        addRosterSummary(builder, encounter);

        // Campaign ID
        if (encounter.getCampaign() != null) {
            builder.campaignId(encounter.getCampaign().getId());
        }

        // Environment ID
        if (encounter.getEnvironment() != null) {
            builder.environmentId(encounter.getEnvironment().getId());
        }

        // Original encounter ID
        if (encounter.getOriginalEncounter() != null) {
            builder.originalEncounterId(encounter.getOriginalEncounter().getId());
        }

        // Adversaries list
        if (encounter.getEncounterAdversaries() != null) {
            List<EncounterResponse.EncounterAdversaryResponse> adversariesList =
                    encounter.getEncounterAdversaries().stream()
                    .map(ea -> toEncounterAdversaryResponse(ea, ExpandUtil.shouldExpand(expand, "adversaryDetails")))
                    .collect(Collectors.toList());
            builder.adversaries(adversariesList);
        }

        // Expanded relationships
        if (ExpandUtil.shouldExpand(expand, "creator")) {
            User creator = encounter.getCreatedBy();
            builder.creator(UserResponse.builder()
                    .id(creator.getId())
                    .username(creator.getUsername())
                    .avatarUrl(creator.getAvatarUrl())
                    .build());
        }

        if (ExpandUtil.shouldExpand(expand, "campaign") && encounter.getCampaign() != null) {
            Campaign campaign = encounter.getCampaign();
            builder.campaign(CampaignResponse.builder()
                    .id(campaign.getId())
                    .name(campaign.getName())
                    .description(campaign.getDescription())
                    .creatorId(campaign.getCreator().getId())
                    .createdAt(campaign.getCreatedAt())
                    .lastModifiedAt(campaign.getLastModifiedAt())
                    .deletedAt(campaign.getDeletedAt())
                    .build());
        }

        if (ExpandUtil.shouldExpand(expand, "environment") && encounter.getEnvironment() != null) {
            builder.environment(toEnvironmentResponse(encounter.getEnvironment()));
        }

        if (ExpandUtil.shouldExpand(expand, "originalEncounter") && encounter.getOriginalEncounter() != null) {
            builder.originalEncounter(toResponse(encounter.getOriginalEncounter(), Set.of()));
        }

        return builder.build();
    }

    /**
     * Converts an EncounterAdversary entity to EncounterAdversaryResponse DTO.
     */
    private EncounterResponse.EncounterAdversaryResponse toEncounterAdversaryResponse(
            EncounterAdversary ea, boolean expandAdversary) {

        EncounterResponse.EncounterAdversaryResponse.EncounterAdversaryResponseBuilder builder =
                EncounterResponse.EncounterAdversaryResponse.builder()
                .id(ea.getId())
                .adversaryId(ea.getAdversary().getId())
                .label(ea.getLabel())
                .tierOverride(ea.getTierOverride())
                .displayOrder(ea.getDisplayOrder());

        // Expand full adversary if requested. Built as a slim projection (not the full
        // AdversaryService#toResponse shape) rather than fetching experiences/features/damage
        // for every instance in the list -- but a restricted adversary must still redact rather
        // than leak its name/tier/type/difficulty/hitPointMax to a caller who cannot browse it.
        if (expandAdversary) {
            Adversary adversary = ea.getAdversary();
            if (contentAccessService.mayView(adversary.getIsOfficial(), adversary.getSrd())) {
                builder.adversary(AdversaryResponse.builder()
                        .id(adversary.getId())
                        .name(adversary.getName())
                        .tier(adversary.getTier())
                        .adversaryType(adversary.getAdversaryType())
                        .difficulty(adversary.getDifficulty())
                        .hitPointMax(adversary.getHitPointMax())
                        .build());
            } else {
                builder.adversary(ContentRedaction.stub(AdversaryResponse::new, adversary.getId(),
                        adversary.getExpansion() != null ? adversary.getExpansion().getName() : null));
            }
        }

        // Derived retiered statistics, computed on read rather than stored
        ImprovisedTierStatistics.forTier(ea.getTierOverride()).ifPresent(stats ->
                builder.retieredStatistics(EncounterResponse.RetieredStatisticsResponse.builder()
                        .tier(stats.tier())
                        .attackModifier(stats.attackModifier())
                        .difficulty(stats.difficulty())
                        .majorThreshold(stats.majorThreshold())
                        .severeThreshold(stats.severeThreshold())
                        .damageDiceRange(stats.damageDiceRange())
                        .build()));

        return builder.build();
    }

    /**
     * Converts an Environment entity to EnvironmentResponse DTO (unexpanded).
     * <p>
     * A restricted environment redacts here rather than leaking its full stat block -- this is
     * a separate code path from {@code EnvironmentService#toResponse} (an encounter embeds its
     * environment rather than expanding it through that service), so the gating check has to be
     * repeated rather than inherited for free.
     * </p>
     */
    private EnvironmentResponse toEnvironmentResponse(Environment environment) {
        if (!contentAccessService.mayView(environment.getIsOfficial(), environment.getSrd())) {
            return ContentRedaction.stub(EnvironmentResponse::new, environment.getId(),
                    environment.getExpansion() != null ? environment.getExpansion().getName() : null);
        }

        return EnvironmentResponse.builder()
                .id(environment.getId())
                .name(environment.getName())
                .tier(environment.getTier())
                .environmentType(environment.getEnvironmentType())
                .description(environment.getDescription())
                .impulses(environment.getImpulses())
                .difficulty(environment.getDifficulty())
                .difficultySpecial(environment.getDifficultySpecial())
                .potentialAdversaries(environment.getPotentialAdversaries())
                .isOfficial(environment.getIsOfficial())
                .srd(environment.getSrd())
                .isPublic(environment.getIsPublic())
                .expansionId(environment.getExpansion().getId())
                .expansionName(environment.getExpansion().getName())
                .creatorId(environment.getCreatedBy().getId())
                .createdAt(environment.getCreatedAt())
                .lastModifiedAt(environment.getLastModifiedAt())
                .deletedAt(environment.getDeletedAt())
                .build();
    }

    /**
     * Tier range and count per type of the adversaries the caller may see. A restricted one is
     * left out, so the summary does not give away what its stub hides.
     */
    private void addRosterSummary(EncounterResponse.EncounterResponseBuilder builder, Encounter encounter) {
        Map<AdversaryType, Integer> typeCounts = new EnumMap<>(AdversaryType.class);
        IntSummaryStatistics tiers = new IntSummaryStatistics();

        for (EncounterAdversary instance : encounter.getEncounterAdversaries()) {
            Adversary adversary = instance.getAdversary();
            if (!contentAccessService.mayView(adversary.getIsOfficial(), adversary.getSrd())) {
                continue;
            }
            typeCounts.merge(adversary.getAdversaryType(), 1, Integer::sum);
            tiers.accept(instance.getTierOverride() != null ? instance.getTierOverride() : adversary.getTier());
        }

        builder.adversaryTypeCounts(typeCounts);
        if (tiers.getCount() > 0) {
            builder.lowestTier(tiers.getMin()).highestTier(tiers.getMax());
        }
    }

    /**
     * Builds the {@link BattlePointCalculator.Adjustments} record from the four adjustments the GM
     * chooses. {@link BattlePointCalculator.Adjustments#forRoster} sets the other two.
     */
    private BattlePointCalculator.Adjustments toAdjustments(Encounter encounter) {
        return new BattlePointCalculator.Adjustments(
                Boolean.TRUE.equals(encounter.getAdjustmentEasier()),
                false, // two or more Solos: set by forRoster
                Boolean.TRUE.equals(encounter.getAdjustmentBonusDamage()),
                Boolean.TRUE.equals(encounter.getAdjustmentLowerTier()),
                false, // no Bruisers, Hordes, Leaders or Solos: set by forRoster
                Boolean.TRUE.equals(encounter.getAdjustmentHarder()));
    }

    /**
     * Extracts the {@link AdversaryType} of each of an encounter's adversary instances, for
     * {@link BattlePointCalculator#spentPoints}. Instances with no adversary or no type
     * resolved (should not normally occur given the FK constraint) are skipped.
     */
    private List<AdversaryType> toAdversaryTypes(Encounter encounter) {
        if (encounter.getEncounterAdversaries() == null) {
            return List.of();
        }
        return encounter.getEncounterAdversaries().stream()
                .filter(ea -> ea.getAdversary() != null && ea.getAdversary().getAdversaryType() != null)
                .map(ea -> ea.getAdversary().getAdversaryType())
                .collect(Collectors.toList());
    }

    /**
     * Resolves the effective list of adversary entries to apply, preferring the richer
     * {@code adversaries} field over the deprecated bare {@code adversaryIds} list.
     *
     * @param entries The richer adversary entries from the request, may be null
     * @param legacyIds The deprecated bare adversary ID list from the request, may be null
     * @return The entries to apply; empty if neither field was provided
     */
    private List<CreateEncounterRequest.AdversaryEntry> resolveAdversaryEntries(
            List<CreateEncounterRequest.AdversaryEntry> entries, List<Long> legacyIds) {
        if (entries != null) {
            return entries;
        }
        if (legacyIds != null) {
            return legacyIds.stream()
                    .map(id -> CreateEncounterRequest.AdversaryEntry.builder().adversaryId(id).build())
                    .collect(Collectors.toList());
        }
        return List.of();
    }

    /**
     * The adversaries an encounter holds now, in order, as a request would list them.
     */
    private List<CreateEncounterRequest.AdversaryEntry> toAdversaryEntries(Encounter encounter) {
        return encounter.getEncounterAdversaries().stream()
                .sorted(Comparator.comparing(EncounterAdversary::getDisplayOrder))
                .map(instance -> new CreateEncounterRequest.AdversaryEntry(
                        instance.getAdversary().getId(), instance.getLabel(), instance.getTierOverride()))
                .toList();
    }

    /**
     * Looks up an active campaign that the user may put an encounter in.
     *
     * @throws EntityNotFoundException if no active campaign exists with that ID
     * @throws InsufficientPermissionsException if the user is not a game master of it
     */
    private Campaign findCampaignToAttach(Long campaignId, Authentication auth) {
        Campaign campaign = campaignRepository.findActiveById(campaignId)
                .orElseThrow(() -> new EntityNotFoundException("Campaign not found with id: " + campaignId));
        campaignService.validateGameMasterAccess(campaign, auth, "add encounters to");
        return campaign;
    }

    /**
     * Replaces an encounter's adversaries with the given entries, in that order.
     * <p>
     * The caller must be able to view every adversary the encounter does not hold yet. One that it
     * already holds can stay, and be used more often, whoever may view it: a copy of a public
     * encounter would be impossible to save otherwise.
     * </p>
     *
     * @param encounter The encounter to change
     * @param entries The adversaries it should hold
     * @param auth Authentication context
     * @throws EntityNotFoundException if a new adversary does not exist or the caller cannot view it
     */
    private void replaceAdversaries(
            Encounter encounter, List<CreateEncounterRequest.AdversaryEntry> entries, Authentication auth) {
        Map<Long, Adversary> alreadyHeld = encounter.getEncounterAdversaries().stream()
                .map(EncounterAdversary::getAdversary)
                .collect(Collectors.toMap(Adversary::getId, adversary -> adversary, (first, same) -> first));
        encounter.getEncounterAdversaries().clear();

        int displayOrder = 0;
        for (CreateEncounterRequest.AdversaryEntry entry : entries) {
            Adversary held = alreadyHeld.get(entry.getAdversaryId());
            encounter.getEncounterAdversaries().add(EncounterAdversary.builder()
                    .encounter(encounter)
                    .adversary(held != null ? held : findViewableAdversary(entry.getAdversaryId(), auth))
                    .label(entry.getLabel())
                    .tierOverride(entry.getTierOverride())
                    .displayOrder(displayOrder++)
                    .build());
        }
    }

    /**
     * Looks up an adversary that the user may put in an encounter.
     *
     * @param adversaryId The adversary ID
     * @param auth Authentication context
     * @return The adversary
     * @throws EntityNotFoundException if no active adversary has that ID or the user cannot view it
     */
    private Adversary findViewableAdversary(Long adversaryId, Authentication auth) {
        Adversary adversary = adversaryRepository.findByIdAndDeletedAtIsNull(adversaryId)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + adversaryId));
        adversaryService.validateViewPermission(adversary, auth);
        return adversary;
    }

    /**
     * Looks up an environment that the user may put in an encounter.
     *
     * @param environmentId The environment ID
     * @param auth Authentication context
     * @return The environment
     * @throws EntityNotFoundException if no active environment has that ID or the user cannot view it
     */
    private Environment findViewableEnvironment(Long environmentId, Authentication auth) {
        Environment environment = environmentRepository.findByIdAndDeletedAtIsNull(environmentId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "Environment not found with id: " + environmentId));
        environmentService.validateViewPermission(environment, auth);
        return environment;
    }

    /**
     * Whether an encounter already takes place in the given environment. If so, a save that sends it
     * again may keep it, whoever may view it.
     *
     * @param encounter The encounter
     * @param environmentId The environment ID sent
     * @return true if it is the encounter's environment
     */
    private boolean isEnvironmentOf(Encounter encounter, Long environmentId) {
        return encounter.getEnvironment() != null && encounter.getEnvironment().getId().equals(environmentId);
    }

    /**
     * Returns the next display order for a new instance appended to an encounter's adversary
     * list -- one past the current highest, or 0 if the encounter has no adversaries yet.
     *
     * @param encounter The encounter a new instance is being added to
     * @return The display order to assign to the new instance
     */
    private int nextDisplayOrder(Encounter encounter) {
        if (encounter.getEncounterAdversaries() == null || encounter.getEncounterAdversaries().isEmpty()) {
            return 0;
        }
        return encounter.getEncounterAdversaries().stream()
                .mapToInt(EncounterAdversary::getDisplayOrder)
                .max()
                .orElse(-1) + 1;
    }

    /**
     * Coalesces a nullable Boolean to {@code false}, for building entity defaults from request
     * fields that are optional and default to off.
     */
    private boolean nullToFalse(Boolean value) {
        return Boolean.TRUE.equals(value);
    }
}
