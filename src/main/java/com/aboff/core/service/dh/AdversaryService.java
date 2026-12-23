package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.dto.dh.request.CreateAdversaryRequest;
import com.aboff.core.model.dto.dh.request.UpdateAdversaryRequest;
import com.aboff.core.model.dto.dh.response.AdversaryResponse;
import com.aboff.core.model.dto.dh.response.ExpansionResponse;
import com.aboff.core.model.dto.dh.response.ExperienceResponse;
import com.aboff.core.model.dto.dh.response.FeatureResponse;
import com.aboff.core.model.dto.response.PagedResponse;
import com.aboff.core.model.dto.response.UserResponse;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.enums.AdversaryType;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.ExperienceRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.ExpansionRepository;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.aboff.core.util.ContentRedaction;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.aboff.core.event.EntityChangeEvent;
import com.aboff.core.util.ExpandUtil;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service for managing Adversary entities.
 * <p>
 * Handles business logic for CRUD operations, pagination, soft deletion,
 * relationship expansion, and permission validation.
 * </p>
 * <p>
 * Permission model:
 * </p>
 * <ul>
 *   <li>Official adversaries: Only OWNER role can modify</li>
 *   <li>Non-official adversaries: Creator OR MODERATOR+ can modify</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdversaryService {

    private final AdversaryRepository adversaryRepository;
    private final ExpansionRepository expansionRepository;
    private final FeatureService featureService;
    private final ExperienceRepository experienceRepository;
    private final UserRepository userRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditLogger auditLogger;
    private final ContentAccessService contentAccessService;

    /**
     * Retrieves a paginated list of adversaries accessible to the authenticated user.
     *
     * @param page Zero-based page number
     * @param size Number of items per page
     * @param includeDeleted Whether to include soft-deleted adversaries (ADMIN+ only)
     * @param expansionId Optional filter for expansion ID
     * @param tier Optional filter for one or more tiers (1-4); matches adversaries whose tier
     *             is any value in the list
     * @param adversaryType Optional filter for adversary type
     * @param isOfficial Optional filter for official status
     * @param name Optional filter for name (partial match)
     * @param expand Comma-separated list of relationships to expand
     * @param auth Authentication context
     * @return Paginated response containing adversaries
     */
    @Transactional(readOnly = true)
    public PagedResponse<AdversaryResponse> getAllAdversaries(
            int page,
            int size,
            boolean includeDeleted,
            Long expansionId,
            List<Integer> tier,
            AdversaryType adversaryType,
            Boolean isOfficial,
            String name,
            String expand,
            Authentication auth) {

        size = Math.min(size, 100);
        Pageable pageable = PageRequest.of(page, size, Sort.by("id").ascending());
        Page<Adversary> adversaryPage;

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (contentAccessService.resolveIncludeDeleted(includeDeleted)) {
            adversaryPage = adversaryRepository.findAllWithFilters(
                    expansionId, tier, adversaryType, isOfficial, name, true, pageable);
        } else {
            adversaryPage = adversaryRepository.findAccessibleWithFilters(
                    user.getId(), expansionId, tier, adversaryType, isOfficial, name,
                    contentAccessService.includeNonSrd(), pageable);
        }

        Set<String> expandSet = ExpandUtil.parseExpand(expand);

        return PagedResponse.<AdversaryResponse>builder()
                .content(adversaryPage.getContent().stream()
                        .map(adversary -> toResponse(adversary, expandSet))
                        .toList())
                .totalElements(adversaryPage.getTotalElements())
                .totalPages(adversaryPage.getTotalPages())
                .currentPage(adversaryPage.getNumber())
                .pageSize(adversaryPage.getSize())
                .build();
    }

    /**
     * Retrieves a single adversary by ID.
     *
     * @param id The adversary ID
     * @param expand Comma-separated list of relationships to expand
     * @param auth Authentication context
     * @return AdversaryResponse containing the adversary details
     * @throws EntityNotFoundException if the adversary is not found or not accessible
     */
    @Transactional(readOnly = true)
    public AdversaryResponse getAdversaryById(Long id, String expand, Authentication auth) {
        Adversary adversary = adversaryRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + id));

        validateViewPermission(adversary, auth);

        Set<String> expandSet = ExpandUtil.parseExpand(expand);
        return toResponse(adversary, expandSet);
    }

    /**
     * Creates a new adversary.
     *
     * @param request The creation request containing adversary details
     * @param auth Authentication context
     * @return AdversaryResponse containing the created adversary
     * @throws EntityNotFoundException if referenced entities are not found
     */
    @Transactional
    public AdversaryResponse createAdversary(CreateAdversaryRequest request, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User creator = userDetails.getUser();

        validateThresholds(request.getMajorThreshold(), request.getSevereThreshold());

        Expansion expansion = expansionRepository.findByIdAndDeletedAtIsNull(request.getExpansionId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Expansion not found with id: " + request.getExpansionId()));

        Adversary adversary = Adversary.builder()
                .name(request.getName())
                .tier(request.getTier())
                .adversaryType(request.getAdversaryType())
                .description(request.getDescription())
                .motivesAndTactics(request.getMotivesAndTactics())
                .difficulty(request.getDifficulty())
                .majorThreshold(request.getMajorThreshold())
                .severeThreshold(request.getSevereThreshold() != null ? request.getSevereThreshold()
                        : request.getMajorThreshold())
                .hitPointMax(request.getHitPointMax() != null ? request.getHitPointMax() : 0)
                .stressMax(request.getStressMax() != null ? request.getStressMax() : 0)
                .attackModifier(request.getAttackModifier())
                .weaponName(request.getWeaponName())
                .attackRange(request.getAttackRange())
                .expansion(expansion)
                .createdBy(creator)
                .isOfficial(resolveIsOfficial(creator, request.getIsOfficial()))
                .srd(contentAccessService.resolveSrd(creator, request.getSrd()))
                .isPublic(request.getIsPublic() != null ? request.getIsPublic() : false)
                .build();

        if (request.getDamage() != null) {
            adversary.setDamage(toDamageRoll(request.getDamage()));
        }

        if (request.getOriginalAdversaryId() != null) {
            Adversary original = adversaryRepository.findByIdAndDeletedAtIsNull(request.getOriginalAdversaryId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Original adversary not found with id: " + request.getOriginalAdversaryId()));
            adversary.setOriginalAdversary(original);
        }

        if (request.getEvolvesIntoAdversaryId() != null) {
            Adversary evolvesInto = adversaryRepository.findByIdAndDeletedAtIsNull(request.getEvolvesIntoAdversaryId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Evolves-into adversary not found with id: " + request.getEvolvesIntoAdversaryId()));
            adversary.setEvolvesIntoAdversary(evolvesInto);
        }

        if (request.getExperienceIds() != null && !request.getExperienceIds().isEmpty()) {
            Set<Experience> experiences = new HashSet<>(
                    experienceRepository.findAllById(request.getExperienceIds()));
            adversary.setExperiences(experiences);
        }

        Set<Feature> resolvedFeatures = featureService.resolveFeatures(
                request.getFeatureIds() != null ? new ArrayList<>(request.getFeatureIds()) : null,
                request.getFeatures());
        if (resolvedFeatures != null) {
            adversary.setFeatures(resolvedFeatures);
        }

        Adversary savedAdversary = adversaryRepository.save(adversary);
        eventPublisher.publishEvent(new EntityChangeEvent(this, savedAdversary, EntityChangeEvent.ChangeType.CREATED));
        auditLogger.log(AuditAction.ADVERSARY_CREATED, AuditContext.forUser(auth).build(),
                "\"" + savedAdversary.getName() + "\" (adversary_id: " + savedAdversary.getId() + ")");

        return toResponse(savedAdversary, Set.of());
    }

    /**
     * Creates multiple adversaries in a bulk operation.
     *
     * @param requests List of creation requests
     * @param auth Authentication context
     * @return List of created adversary responses
     */
    @Transactional
    public List<AdversaryResponse> createAdversariesBulk(
            List<CreateAdversaryRequest> requests, Authentication auth) {
        List<AdversaryResponse> responses = requests.stream()
                .map(request -> createAdversary(request, auth))
                .toList();

        auditLogger.log(AuditAction.ADVERSARY_BATCH_CREATED, AuditContext.forUser(auth).build(),
                responses.size() + " adversaries created in bulk");

        return responses;
    }

    /**
     * Updates an existing adversary.
     *
     * @param id The adversary ID to update
     * @param request The update request containing new adversary details
     * @param auth Authentication context
     * @return AdversaryResponse containing the updated adversary
     * @throws EntityNotFoundException if the adversary or referenced entities are not found
     * @throws InsufficientPermissionsException if user lacks permission to modify
     */
    @Transactional
    public AdversaryResponse updateAdversary(Long id, UpdateAdversaryRequest request, Authentication auth) {
        Adversary adversary = adversaryRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + id));

        validateModifyPermission(adversary, auth);

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        // Partial updates - only update non-null fields
        if (request.getName() != null) {
            adversary.setName(request.getName());
        }
        if (request.getTier() != null) {
            adversary.setTier(request.getTier());
        }
        if (request.getAdversaryType() != null) {
            adversary.setAdversaryType(request.getAdversaryType());
        }
        if (request.getDescription() != null) {
            adversary.setDescription(request.getDescription());
        }
        if (request.getMotivesAndTactics() != null) {
            adversary.setMotivesAndTactics(request.getMotivesAndTactics());
        }
        if (request.getDifficulty() != null) {
            adversary.setDifficulty(request.getDifficulty());
        }
        if (request.getMajorThreshold() != null) {
            adversary.setMajorThreshold(request.getMajorThreshold());
        }
        if (request.getSevereThreshold() != null) {
            adversary.setSevereThreshold(request.getSevereThreshold());
        }
        if (request.getHitPointMax() != null) {
            adversary.setHitPointMax(request.getHitPointMax());
        }
        if (request.getHitPointMarked() != null) {
            adversary.setHitPointMarked(request.getHitPointMarked());
        }
        if (request.getStressMax() != null) {
            adversary.setStressMax(request.getStressMax());
        }
        if (request.getStressMarked() != null) {
            adversary.setStressMarked(request.getStressMarked());
        }
        if (request.getAttackModifier() != null) {
            adversary.setAttackModifier(request.getAttackModifier());
        }
        if (request.getWeaponName() != null) {
            adversary.setWeaponName(request.getWeaponName());
        }
        if (request.getAttackRange() != null) {
            adversary.setAttackRange(request.getAttackRange());
        }
        if (request.getDamage() != null) {
            adversary.setDamage(toDamageRoll(request.getDamage()));
        }
        if (request.getIsOfficial() != null) {
            adversary.setIsOfficial(resolveIsOfficial(user, request.getIsOfficial()));
        }
        if (request.getSrd() != null) {
            adversary.setSrd(contentAccessService.resolveSrd(user, request.getSrd()));
        }
        if (request.getIsPublic() != null) {
            adversary.setIsPublic(request.getIsPublic());
        }
        if (request.getEvolvesIntoAdversaryId() != null) {
            Adversary evolvesInto = adversaryRepository.findByIdAndDeletedAtIsNull(request.getEvolvesIntoAdversaryId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Evolves-into adversary not found with id: " + request.getEvolvesIntoAdversaryId()));
            adversary.setEvolvesIntoAdversary(evolvesInto);
        }

        // Validate thresholds after updates
        validateThresholds(adversary.getMajorThreshold(), adversary.getSevereThreshold());
        validateMarkedValues(adversary);

        // Update relationships if provided
        if (request.getExperienceIds() != null) {
            Set<Experience> experiences = new HashSet<>(
                    experienceRepository.findAllById(request.getExperienceIds()));
            adversary.setExperiences(experiences);
        }
        Set<Feature> resolvedUpdateFeatures = featureService.resolveFeatures(
                request.getFeatureIds() != null ? new ArrayList<>(request.getFeatureIds()) : null,
                request.getFeatures());
        if (resolvedUpdateFeatures != null) {
            adversary.setFeatures(resolvedUpdateFeatures);
        }

        Adversary updatedAdversary = adversaryRepository.save(adversary);
        eventPublisher.publishEvent(new EntityChangeEvent(this, updatedAdversary, EntityChangeEvent.ChangeType.UPDATED));
        auditLogger.log(AuditAction.ADVERSARY_UPDATED, AuditContext.forUser(auth).build(),
                "adversary_id: " + updatedAdversary.getId());

        return toResponse(updatedAdversary, Set.of());
    }

    /**
     * Soft deletes an adversary.
     *
     * @param id The adversary ID to delete
     * @param auth Authentication context
     * @throws EntityNotFoundException if the adversary is not found
     * @throws InsufficientPermissionsException if user lacks permission to delete
     */
    @Transactional
    public void deleteAdversary(Long id, Authentication auth) {
        Adversary adversary = adversaryRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + id));

        validateModifyPermission(adversary, auth);

        adversary.softDelete();
        adversaryRepository.save(adversary);
        eventPublisher.publishEvent(new EntityChangeEvent(this, adversary, EntityChangeEvent.ChangeType.SOFT_DELETED));
        auditLogger.log(AuditAction.ADVERSARY_DELETED, AuditContext.forUser(auth).build(),
                "adversary_id: " + id);
    }

    /**
     * Restores a soft-deleted adversary.
     * Only ADMIN or OWNER can restore adversaries.
     *
     * @param id The adversary ID to restore
     * @param auth Authentication context
     * @return AdversaryResponse containing the restored adversary
     * @throws EntityNotFoundException if the adversary is not found
     * @throws IllegalStateException if the adversary is not deleted
     * @throws InsufficientPermissionsException if user lacks ADMIN+ role
     */
    @Transactional
    public AdversaryResponse restoreAdversary(Long id, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (!roleHierarchyService.hasRoleOrHigher(user, Role.ADMIN)) {
            throw new InsufficientPermissionsException("Only admins can restore adversaries");
        }

        Adversary adversary = adversaryRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + id));

        if (!adversary.isDeleted()) {
            throw new IllegalStateException("Adversary with id " + id + " is not deleted");
        }

        adversary.restore();
        Adversary restoredAdversary = adversaryRepository.save(adversary);
        eventPublisher.publishEvent(new EntityChangeEvent(this, restoredAdversary, EntityChangeEvent.ChangeType.RESTORED));
        auditLogger.log(AuditAction.ADVERSARY_RESTORED, AuditContext.forUser(auth).build(),
                "adversary_id: " + id);

        return toResponse(restoredAdversary, Set.of());
    }

    /**
     * Creates a copy of an existing adversary for the authenticated user.
     *
     * @param id The ID of the adversary to copy
     * @param auth Authentication context
     * @return AdversaryResponse containing the new copy
     * @throws EntityNotFoundException if the original adversary is not found
     */
    @Transactional
    public AdversaryResponse copyAdversary(Long id, Authentication auth) {
        Adversary original = adversaryRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new EntityNotFoundException("Adversary not found with id: " + id));

        validateViewPermission(original, auth);

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User creator = userDetails.getUser();

        Adversary copy = Adversary.builder()
                .name(original.getName() + " (Copy)")
                .tier(original.getTier())
                .adversaryType(original.getAdversaryType())
                .description(original.getDescription())
                .motivesAndTactics(original.getMotivesAndTactics())
                .difficulty(original.getDifficulty())
                .majorThreshold(original.getMajorThreshold())
                .severeThreshold(original.getSevereThreshold())
                .hitPointMax(original.getHitPointMax())
                .stressMax(original.getStressMax())
                .attackModifier(original.getAttackModifier())
                .weaponName(original.getWeaponName())
                .attackRange(original.getAttackRange())
                .damage(original.getDamage())
                .expansion(original.getExpansion())
                .createdBy(creator)
                .originalAdversary(original)
                .isOfficial(false)
                .isPublic(false)
                .experiences(new HashSet<>(original.getExperiences()))
                .features(new HashSet<>(original.getFeatures()))
                .build();

        Adversary savedCopy = adversaryRepository.save(copy);
        eventPublisher.publishEvent(new EntityChangeEvent(this, savedCopy, EntityChangeEvent.ChangeType.CREATED));
        auditLogger.log(AuditAction.ADVERSARY_COPIED, AuditContext.forUser(auth).build(),
                "adversary_id: " + id + " → copy_id: " + savedCopy.getId());

        return toResponse(savedCopy, Set.of());
    }

    /**
     * Resolves the official flag a create or update request may actually apply.
     * <p>
     * Unlike weapons, armor, and loot, adversaries are authored as homebrew by ordinary users
     * through unrestricted create and update endpoints, so only MODERATOR+ may mark content
     * official. A requested official flag from anyone else is silently coerced to false rather
     * than rejected, which keeps existing clients working and avoids a new error path.
     * </p>
     *
     * @param user The user performing the create or update
     * @param requestedIsOfficial The requested official flag, may be null
     * @return true only when the user is MODERATOR+ and explicitly requested official status
     */
    private boolean resolveIsOfficial(User user, Boolean requestedIsOfficial) {
        boolean canMarkOfficial = roleHierarchyService.hasRoleOrHigher(user, Role.MODERATOR);

        if (!canMarkOfficial && Boolean.TRUE.equals(requestedIsOfficial)) {
            log.warn("User id={} with role={} requested official status; coercing isOfficial to false",
                    user.getId(), user.getRole());
        }

        return canMarkOfficial && Boolean.TRUE.equals(requestedIsOfficial);
    }

    /**
     * Validates that the authenticated user has permission to modify the adversary.
     * <ul>
     *   <li>Official adversaries: Only OWNER role can modify</li>
     *   <li>Non-official adversaries: Creator OR MODERATOR+ can modify</li>
     * </ul>
     *
     * @param adversary The adversary being modified
     * @param auth Authentication context
     * @throws InsufficientPermissionsException if user lacks permission
     */
    private void validateModifyPermission(Adversary adversary, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        if (adversary.getIsOfficial()) {
            // Official adversaries: Only OWNER can modify
            if (user.getRole() != Role.OWNER) {
                throw new InsufficientPermissionsException(
                        "Only owners can modify official adversaries");
            }
        } else {
            // Non-official: Creator OR Moderator+ can modify
            boolean isCreator = adversary.getCreatedBy().getId().equals(user.getId());
            boolean isModeratorPlus = roleHierarchyService.hasRoleOrHigher(user, Role.MODERATOR);

            if (!isCreator && !isModeratorPlus) {
                throw new InsufficientPermissionsException(
                        "You do not have permission to modify this adversary");
            }
        }
    }

    /**
     * Validates that the authenticated user has permission to view the adversary.
     * Private non-official adversaries are only visible to creator and moderators+.
     * <p>
     * Package-private rather than private: {@code EncounterRunService} delegates here to decide
     * which adversaries a user may add to a fight.
     * </p>
     *
     * @param adversary The adversary being viewed
     * @param auth Authentication context
     * @throws EntityNotFoundException if user cannot view the adversary
     */
    void validateViewPermission(Adversary adversary, Authentication auth) {
        if (adversary.getIsOfficial() || adversary.getIsPublic()) {
            return; // Anyone can view official or public adversaries
        }

        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        User user = userDetails.getUser();

        boolean isCreator = adversary.getCreatedBy().getId().equals(user.getId());
        boolean isModeratorPlus = roleHierarchyService.hasRoleOrHigher(user, Role.MODERATOR);

        if (!isCreator && !isModeratorPlus) {
            throw new EntityNotFoundException("Adversary not found with id: " + adversary.getId());
        }
    }

    /**
     * Validates that severe threshold is greater than or equal to major threshold.
     */
    private void validateThresholds(Integer majorThreshold, Integer severeThreshold) {
        if (majorThreshold != null && severeThreshold != null
                && severeThreshold < majorThreshold) {
            log.warn("Threshold validation failed: majorThreshold={}, severeThreshold={}", majorThreshold, severeThreshold);
            throw new IllegalArgumentException(
                    "Severe threshold must be greater than or equal to major threshold");
        }
    }

    /**
     * Validates that marked values don't exceed maximum values.
     */
    private void validateMarkedValues(Adversary adversary) {
        if (adversary.getHitPointMarked() > adversary.getHitPointMax()) {
            log.warn("Marked value validation failed for adversary id={}: hitPointMarked={} > hitPointMax={}",
                    adversary.getId(), adversary.getHitPointMarked(), adversary.getHitPointMax());
            throw new IllegalArgumentException(
                    "Hit points marked cannot exceed hit points max");
        }
        if (adversary.getStressMarked() > adversary.getStressMax()) {
            log.warn("Marked value validation failed for adversary id={}: stressMarked={} > stressMax={}",
                    adversary.getId(), adversary.getStressMarked(), adversary.getStressMax());
            throw new IllegalArgumentException(
                    "Stress marked cannot exceed stress max");
        }
    }

    /**
     * Converts a DamageRollRequest to a DamageRoll embeddable.
     */
    private DamageRoll toDamageRoll(CreateAdversaryRequest.DamageRollRequest request) {
        return DamageRoll.builder()
                .diceCount(request.getDiceCount())
                .diceType(request.getDiceType())
                .modifier(request.getModifier())
                .damageType(request.getDamageType())
                .build();
    }

    /**
     * Converts a DamageRollRequest to a DamageRoll embeddable (for update requests).
     */
    private DamageRoll toDamageRoll(UpdateAdversaryRequest.DamageRollRequest request) {
        if (request.getDiceType() == null) {
            return null;
        }
        return DamageRoll.builder()
                .diceCount(request.getDiceCount())
                .diceType(request.getDiceType())
                .modifier(request.getModifier())
                .damageType(request.getDamageType())
                .build();
    }

    /**
     * Converts an Adversary entity to AdversaryResponse DTO.
     */
    private AdversaryResponse toResponse(Adversary adversary, Set<String> expand) {
        if (!contentAccessService.mayView(adversary.getIsOfficial(), adversary.getSrd())) {
            return ContentRedaction.stub(AdversaryResponse::new, adversary.getId(),
                    adversary.getExpansion() != null ? adversary.getExpansion().getName() : null);
        }

        AdversaryResponse.AdversaryResponseBuilder builder = AdversaryResponse.builder()
                .id(adversary.getId())
                .name(adversary.getName())
                .tier(adversary.getTier())
                .adversaryType(adversary.getAdversaryType())
                .description(adversary.getDescription())
                .motivesAndTactics(adversary.getMotivesAndTactics())
                .difficulty(adversary.getDifficulty())
                .majorThreshold(adversary.getMajorThreshold())
                .severeThreshold(adversary.getSevereThreshold())
                .hitPointMax(adversary.getHitPointMax())
                .hitPointMarked(adversary.getHitPointMarked())
                .stressMax(adversary.getStressMax())
                .stressMarked(adversary.getStressMarked())
                .attackModifier(adversary.getAttackModifier())
                .weaponName(adversary.getWeaponName())
                .attackRange(adversary.getAttackRange())
                .isOfficial(adversary.getIsOfficial())
                .srd(adversary.getSrd())
                .isPublic(adversary.getIsPublic())
                .expansionId(adversary.getExpansion().getId())
                .expansionName(adversary.getExpansion().getName())
                .creatorId(adversary.getCreatedBy().getId())
                .createdAt(adversary.getCreatedAt())
                .lastModifiedAt(adversary.getLastModifiedAt())
                .deletedAt(adversary.getDeletedAt());

        // Damage roll
        if (adversary.getDamage() != null) {
            builder.damage(AdversaryResponse.DamageRollResponse.builder()
                    .diceCount(adversary.getDamage().getDiceCount())
                    .diceType(adversary.getDamage().getDiceType())
                    .modifier(adversary.getDamage().getModifier())
                    .damageType(adversary.getDamage().getDamageType())
                    .notation(adversary.getDamage().toNotation())
                    .build());
        }

        // Original adversary ID
        if (adversary.getOriginalAdversary() != null) {
            builder.originalAdversaryId(adversary.getOriginalAdversary().getId());
        }

        // Evolves-into adversary ID
        if (adversary.getEvolvesIntoAdversary() != null) {
            builder.evolvesIntoAdversaryId(adversary.getEvolvesIntoAdversary().getId());
        }

        // Experience IDs (always included)
        if (adversary.getExperiences() != null && !adversary.getExperiences().isEmpty()) {
            builder.experienceIds(adversary.getExperiences().stream()
                    .map(Experience::getId)
                    .collect(Collectors.toSet()));
        }

        // Feature IDs (always included)
        if (adversary.getFeatures() != null && !adversary.getFeatures().isEmpty()) {
            builder.featureIds(adversary.getFeatures().stream()
                    .map(Feature::getId)
                    .collect(Collectors.toSet()));
        }

        // Expanded relationships
        if (ExpandUtil.shouldExpand(expand, "expansion")) {
            Expansion expansion = adversary.getExpansion();
            builder.expansion(ExpansionResponse.builder()
                    .id(expansion.getId())
                    .name(expansion.getName())
                    .isPublished(expansion.getIsPublished())
                    .createdAt(expansion.getCreatedAt())
                    .lastModifiedAt(expansion.getLastModifiedAt())
                    .deletedAt(expansion.getDeletedAt())
                    .build());
        }

        if (ExpandUtil.shouldExpand(expand, "creator")) {
            User creator = adversary.getCreatedBy();
            builder.creator(UserResponse.builder()
                    .id(creator.getId())
                    .username(creator.getUsername())
                    .avatarUrl(creator.getAvatarUrl())
                    .build());
        }

        if (ExpandUtil.shouldExpand(expand, "originalAdversary") && adversary.getOriginalAdversary() != null) {
            builder.originalAdversary(toResponse(adversary.getOriginalAdversary(), Set.of()));
        }

        if (ExpandUtil.shouldExpand(expand, "evolvesIntoAdversary") && adversary.getEvolvesIntoAdversary() != null) {
            builder.evolvesIntoAdversary(toResponse(adversary.getEvolvesIntoAdversary(), Set.of()));
        }

        if (ExpandUtil.shouldExpand(expand, "experiences") && adversary.getExperiences() != null) {
            builder.experiences(toExperienceResponses(adversary.getExperiences()));
        }

        if (ExpandUtil.shouldExpand(expand, "features") && adversary.getFeatures() != null) {
            builder.features(toFeatureResponses(adversary.getFeatures(), expand));
        }

        return builder.build();
    }

    /**
     * Maps an adversary's experiences to their response DTOs.
     * <p>
     * This is the single mapping used everywhere an adversary's experiences are surfaced as full
     * objects -- both {@link #toResponse}'s {@code ?expand=experiences} and the encounter run's
     * live stat block ({@code EncounterRunResponseMapper}) call this rather than duplicating it. Only
     * {@code id}, {@code description}, {@code modifier}, and timestamps are included -- an
     * adversary-linked experience has no character sheet, companion, or creator, unlike a
     * player's.
     * </p>
     *
     * @param experiences The experiences to map
     * @return The mapped response DTOs, empty if {@code experiences} is null or empty
     */
    public Set<ExperienceResponse> toExperienceResponses(Set<Experience> experiences) {
        if (experiences == null || experiences.isEmpty()) {
            return Set.of();
        }
        return experiences.stream()
                .map(exp -> ExperienceResponse.builder()
                        .id(exp.getId())
                        .description(exp.getDescription())
                        .modifier(exp.getModifier())
                        .createdAt(exp.getCreatedAt())
                        .lastModifiedAt(exp.getLastModifiedAt())
                        .build())
                .collect(Collectors.toSet());
    }

    /**
     * Maps an adversary's features to their response DTOs via {@link FeatureService#toResponse}.
     * <p>
     * This is the single mapping used everywhere an adversary's features are surfaced as full
     * objects -- both {@link #toResponse}'s {@code ?expand=features} and the encounter run's live
     * stat block ({@code EncounterRunResponseMapper}) call this rather than duplicating it.
     * </p>
     *
     * @param features The features to map
     * @param expand The expand set forwarded to {@link FeatureService#toResponse} for each
     *               feature (e.g. to further expand a feature's cost tags or modifiers)
     * @return The mapped response DTOs, empty if {@code features} is null or empty
     */
    public Set<FeatureResponse> toFeatureResponses(Set<Feature> features, Set<String> expand) {
        if (features == null || features.isEmpty()) {
            return Set.of();
        }
        return features.stream()
                .map(feature -> featureService.toResponse(feature, expand))
                .collect(Collectors.toSet());
    }
}
