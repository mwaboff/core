package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.CreateExperienceRequest;
import com.aboff.core.model.dto.dh.request.UpdateExperienceRequest;
import com.aboff.core.model.dto.dh.response.CharacterSheetResponse;
import com.aboff.core.model.dto.dh.response.ExperienceResponse;
import com.aboff.core.model.dto.response.PagedResponse;
import com.aboff.core.model.dto.response.UserResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.Companion;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.repository.dh.ExperienceRepository;
import com.aboff.core.repository.dh.CompanionRepository;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.aboff.core.util.ExpandUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/**
 * Service for managing Experience entities.
 * <p>
 * Handles business logic for CRUD operations on character experiences, including
 * access control validation, pagination, filtering, and relationship expansion.
 * </p>
 * <p>
 * Access control:
 * - Read, filtered (ID lookup, and the {@code characterSheetId}/{@code companionId} filters):
 *   everyone who may see the character sheet, see {@link CharacterSheetAccessService}. This matches
 *   {@code CharacterSheetService.getCharacterSheetById}, which already embeds the same
 *   rows via {@code ?expand=experiences}. A soft-deleted companion is still
 *   excluded from the {@code expand=companion} response, since a soft-deleted record should not
 *   be readable through a side door even where the owning data is.
 * - Read, unfiltered: scoped to the caller's own experiences for a non-privileged caller (via
 *   {@link ExperienceRepository#findByOwnerId}), same as
 *   {@code CharacterSheetService.getAllCharacterSheets}. An unfiltered list is the
 *   user's own collection, not everything they may look up. A privileged caller still
 *   sees everything unfiltered.
 * - Create: Any authenticated user, but the target character sheet/companion's owner
 *   requirement is checked (see {@link #requireOwnerOrModerator}), and a companion experience is
 *   additionally capped at {@link Companion#MAX_EXPERIENCES}.
 * - Update/Delete: Character sheet owner OR users with MODERATOR/ADMIN/OWNER role. For a
 *   companion experience, "owning character sheet" is the companion's own
 *   {@code characterSheet}.
 * </p>
 */
@Service
@RequiredArgsConstructor
public class ExperienceService {

    private final ExperienceRepository experienceRepository;
    private final CharacterSheetRepository characterSheetRepository;
    private final CompanionRepository companionRepository;
    private final UserRepository userRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final CharacterSheetAccessService characterSheetAccessService;
    private final AuditLogger auditLogger;

    /**
     * Retrieves a paginated list of experiences.
     * <p>
     * Optionally filters by character sheet ID or companion ID; either filter is open to everyone
     * who may see the character sheet, see {@link CharacterSheetAccessService}. A
     * {@code companionId} filter targeting a soft-deleted companion 404s the same way
     * {@code GET /api/dh/companions/{id}} does, since a soft-deleted record should not be
     * readable through a side door. An <strong>unfiltered</strong> request is scoped to the
     * caller's own experiences unless the caller is privileged, so it can't be used to enumerate
     * every user's experiences in one call -- see {@link ExperienceRepository#findByOwnerId}.
     * </p>
     *
     * @param page Zero-based page number
     * @param size Number of items per page (max 100)
     * @param characterSheetId Optional filter for character sheet ID
     * @param companionId Optional filter for companion ID
     * @param expand Comma-separated list of relationships to expand (characterSheet, companion, createdBy)
     * @param auth The authentication object containing the current user
     * @return Paginated response containing experiences
     * @throws EntityNotFoundException if a filtered character sheet or companion is not found
     */
    @Transactional(readOnly = true)
    public PagedResponse<ExperienceResponse> getAllExperiences(
            int page,
            int size,
            Long characterSheetId,
            Long companionId,
            String expand,
            Authentication auth) {

        size = Math.min(size, 100);
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());

        Page<Experience> experiencePage;
        if (characterSheetId != null) {
            // Verify character sheet exists and is not deleted
            CharacterSheet characterSheet = characterSheetRepository.findActiveById(characterSheetId)
                    .orElseThrow(() -> new EntityNotFoundException("CharacterSheet not found with id: " + characterSheetId));
            characterSheetAccessService.requireVisible(characterSheet, auth,
                    "CharacterSheet not found with id: " + characterSheetId);

            // Filter by character sheet
            experiencePage = experienceRepository.findByCharacterSheetId(characterSheetId, pageable);
        } else if (companionId != null) {
            // Verify companion exists and is not soft-deleted
            Companion companion = findActiveCompanionOrThrow(companionId);
            characterSheetAccessService.requireVisible(companion.getCharacterSheet(), auth,
                    "Companion not found with id: " + companionId);

            // Filter by companion
            experiencePage = experienceRepository.findByCompanionId(companionId, pageable);
        } else {
            CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
            if (roleHierarchyService.hasModeratorOrHigher(userDetails)) {
                experiencePage = experienceRepository.findAll(pageable);
            } else {
                experiencePage = experienceRepository.findByOwnerId(userDetails.getUserId(), pageable);
            }
        }

        Set<String> expandSet = ExpandUtil.parseExpand(expand);

        return PagedResponse.<ExperienceResponse>builder()
                .content(experiencePage.getContent().stream()
                        .map(experience -> toResponse(experience, expandSet))
                        .toList())
                .totalElements(experiencePage.getTotalElements())
                .totalPages(experiencePage.getTotalPages())
                .currentPage(experiencePage.getNumber())
                .pageSize(experiencePage.getSize())
                .build();
    }

    /**
     * Retrieves a single experience by ID.
     *
     * @param id The experience ID
     * @param expand Comma-separated list of relationships to expand (characterSheet, companion, createdBy)
     * @param auth The authentication object containing the current user
     * @return ExperienceResponse containing the experience details
     * @throws EntityNotFoundException if the experience is not found or its sheet is not there for the user
     */
    @Transactional(readOnly = true)
    public ExperienceResponse getExperienceById(Long id, String expand, Authentication auth) {
        Experience experience = experienceRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + id));
        characterSheetAccessService.requireVisible(sheetOf(experience), auth, "Experience not found with id: " + id);

        Set<String> expandSet = ExpandUtil.parseExpand(expand);
        return toResponse(experience, expandSet);
    }

    /**
     * Creates a new experience for a character or companion.
     * <p>
     * Either way, only the owning character sheet's owner or users with
     * MODERATOR/ADMIN/OWNER role can create the experience -- for a companion experience, the
     * owning character sheet is the companion's own {@code characterSheet}. The creating user
     * is recorded as the createdBy user.
     * </p>
     *
     * @param request The creation request containing experience details
     * @param auth The authentication object containing the current user
     * @return ExperienceResponse containing the created experience
     * @throws EntityNotFoundException if the character sheet or companion is not found
     * @throws IllegalArgumentException if both or neither characterSheetId and companionId are provided
     * @throws InsufficientPermissionsException if the user lacks permission to create
     * @throws IllegalStateException if the target companion is already at {@link Companion#MAX_EXPERIENCES}
     */
    @Transactional
    public ExperienceResponse createExperience(CreateExperienceRequest request, Authentication auth) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        Long userId = userDetails.getUserId();

        // Validate that exactly one of characterSheetId or companionId is provided
        if (request.getCharacterSheetId() == null && request.getCompanionId() == null) {
            throw new IllegalArgumentException("Either characterSheetId or companionId must be provided");
        }
        if (request.getCharacterSheetId() != null && request.getCompanionId() != null) {
            throw new IllegalArgumentException("Cannot provide both characterSheetId and companionId");
        }

        // Get the current user
        User createdByUser = userRepository.findById(userId)
                .orElseThrow(() -> new EntityNotFoundException("User not found with id: " + userId));

        CharacterSheet lockedSheet;
        CharacterSheet characterSheet = null;
        Companion companion = null;

        if (request.getCompanionId() != null) {
            // Handle companion experience
            lockedSheet = characterSheetRepository.findActiveByCompanionIdForUpdate(request.getCompanionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Companion not found with id: " + request.getCompanionId()));
            companion = companionRepository.findById(request.getCompanionId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Companion not found with id: " + request.getCompanionId()));

            requireOwnerOrModerator(companion.getCharacterSheet(), auth,
                    "create an experience for this companion",
                    "Companion not found with id: " + request.getCompanionId());

            // The printed companion sheet has exactly MAX_EXPERIENCES Experience lines -- shared
            // with LevelUpService.validateCompanionExperienceGrants so both the manual/GM path
            // here and the level-up path enforce the same cap. Uncapped, this path also creates
            // a level-up deadlock: a tier transition requires exactly one grant per eligible
            // companion but rejects one already at the cap, so a companion pushed past 5 here
            // could never level up again.
            if (companion.getExperiences().size() >= Companion.MAX_EXPERIENCES) {
                throw new IllegalStateException("Companion " + companion.getId() +
                        " is already at the maximum of " + Companion.MAX_EXPERIENCES + " Experiences");
            }
        } else {
            // Handle character sheet experience
            lockedSheet = characterSheetRepository.findActiveByIdForUpdate(request.getCharacterSheetId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "CharacterSheet not found with id: " + request.getCharacterSheetId()));
            characterSheet = lockedSheet;

            requireOwnerOrModerator(characterSheet, auth,
                    "create an experience for this character sheet",
                    "CharacterSheet not found with id: " + request.getCharacterSheetId());
        }

        // Build the experience
        Experience experience = Experience.builder()
                .characterSheet(characterSheet)
                .companion(companion)
                .createdBy(createdByUser)
                .description(request.getDescription())
                .modifier(request.getModifier() != null ? request.getModifier() : 2)
                .build();

        Experience savedExperience = experienceRepository.save(experience);
        lockedSheet.touch();

        if (companion != null) {
            auditLogger.log(AuditAction.EXPERIENCE_CREATED,
                    AuditContext.forUser(auth).build(),
                    "experience_id: " + savedExperience.getId() + " for companion_id: " + companion.getId());
        } else {
            auditLogger.log(AuditAction.EXPERIENCE_CREATED,
                    AuditContext.forUser(auth).build(),
                    "experience_id: " + savedExperience.getId() + " for character_sheet_id: " + characterSheet.getId());
        }

        return toResponse(savedExperience, Set.of());
    }

    /**
     * Updates an existing experience.
     * <p>
     * Only the character sheet owner or users with MODERATOR/ADMIN/OWNER role
     * can update an experience. Supports partial updates - only non-null fields
     * are updated.
     * </p>
     *
     * @param id The experience ID to update
     * @param request The update request containing new experience details
     * @param auth The authentication object containing the current user
     * @return ExperienceResponse containing the updated experience
     * @throws EntityNotFoundException if the experience is not found
     * @throws InsufficientPermissionsException if the user lacks permission to update
     */
    @Transactional
    public ExperienceResponse updateExperience(Long id, UpdateExperienceRequest request, Authentication auth) {
        CharacterSheet characterSheet = characterSheetRepository.findActiveByExperienceIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + id));
        Experience experience = experienceRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + id));

        // Validate access - must be character sheet owner or moderator+
        validateAccess(experience, auth, "update");

        // Update only non-null fields
        if (request.getDescription() != null) {
            experience.setDescription(request.getDescription());
        }
        if (request.getModifier() != null) {
            experience.setModifier(request.getModifier());
        }

        Experience updatedExperience = experienceRepository.save(experience);
        characterSheet.touch();

        auditLogger.log(AuditAction.EXPERIENCE_UPDATED,
                AuditContext.forUser(auth).build(),
                "experience_id: " + updatedExperience.getId());

        return toResponse(updatedExperience, Set.of());
    }

    /**
     * Deletes an experience (hard delete).
     * <p>
     * Only the character sheet owner or users with MODERATOR/ADMIN/OWNER role
     * can delete an experience. This is a permanent deletion.
     * </p>
     *
     * @param id The experience ID to delete
     * @param auth The authentication object containing the current user
     * @throws EntityNotFoundException if the experience is not found
     * @throws InsufficientPermissionsException if the user lacks permission to delete
     */
    @Transactional
    public void deleteExperience(Long id, Authentication auth) {
        CharacterSheet characterSheet = characterSheetRepository.findActiveByExperienceIdForUpdate(id)
                .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + id));
        Experience experience = experienceRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Experience not found with id: " + id));

        // Validate access - must be character sheet owner or moderator+
        validateAccess(experience, auth, "delete");

        experienceRepository.delete(experience);
        characterSheet.touch();

        auditLogger.log(AuditAction.EXPERIENCE_DELETED,
                AuditContext.forUser(auth).build(),
                "experience_id: " + id);
    }

    /**
     * Loads a companion by id, treating a soft-deleted companion the same as a missing one --
     * mirrors {@code CompanionService.findActiveCompanionOrThrow} so a companion that
     * {@code GET /api/dh/companions/{id}} 404s on cannot be reached indirectly through the
     * {@code companionId} filter here.
     *
     * @param id the companion ID
     * @return the active companion
     * @throws EntityNotFoundException if no active companion exists with that id
     */
    private Companion findActiveCompanionOrThrow(Long id) {
        Companion companion = companionRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Companion not found with id: " + id));
        if (companion.isDeleted()) {
            throw new EntityNotFoundException("Companion not found with id: " + id);
        }
        return companion;
    }

    /**
     * Validates that the current user owns the given character sheet or holds a
     * MODERATOR/ADMIN/OWNER role, throwing otherwise.
     *
     * @param characterSheet The character sheet being acted on, directly or through a companion
     * @param auth The authentication object containing the current user
     * @param operation Describes what is being attempted, for the error message
     * @param notFoundMessage The message for a user who may not see the character sheet
     * @throws EntityNotFoundException if the user may not see the character sheet
     * @throws InsufficientPermissionsException if the user may see it but is neither its owner nor privileged
     */
    private void requireOwnerOrModerator(
            CharacterSheet characterSheet, Authentication auth, String operation, String notFoundMessage) {
        CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
        boolean isOwner = characterSheet.getOwner().getId().equals(userDetails.getUserId());
        boolean isModerator = roleHierarchyService.hasModeratorOrHigher(userDetails);

        if (!isOwner && !isModerator) {
            characterSheetAccessService.requireVisible(characterSheet, auth, notFoundMessage);
            throw new InsufficientPermissionsException("You do not have permission to " + operation);
        }
    }

    /**
     * Validates that the current user has access to modify the experience.
     * <p>
     * Access is granted if the user is the character sheet owner OR has a
     * MODERATOR/ADMIN/OWNER role. For companion experiences, the character sheet
     * owner is determined via the companion's character sheet.
     * </p>
     *
     * @param experience The experience to validate access for
     * @param auth The authentication object containing the current user
     * @param operation The operation being performed (for error message)
     * @throws EntityNotFoundException if the user may not see the character sheet
     * @throws InsufficientPermissionsException if the user may see it but lacks permission
     */
    private void validateAccess(Experience experience, Authentication auth, String operation) {
        requireOwnerOrModerator(sheetOf(experience), auth, operation + " this experience",
                "Experience not found with id: " + experience.getId());
    }

    /**
     * Returns the character sheet an experience belongs to, directly or through a companion.
     *
     * @param experience The experience
     * @return the character sheet
     */
    private CharacterSheet sheetOf(Experience experience) {
        return experience.getCompanion() != null
                ? experience.getCompanion().getCharacterSheet()
                : experience.getCharacterSheet();
    }

    /**
     * Converts an Experience entity to ExperienceResponse DTO.
     * <p>
     * Always includes IDs for relationships. Optionally expands full relationship
     * objects based on the expand set.
     * </p>
     *
     * @param experience The experience entity
     * @param expand Set of relationships to expand
     * @return ExperienceResponse DTO
     */
    private ExperienceResponse toResponse(Experience experience, Set<String> expand) {
        ExperienceResponse.ExperienceResponseBuilder builder = ExperienceResponse.builder()
                .id(experience.getId())
                .createdById(experience.getCreatedBy().getId())
                .description(experience.getDescription())
                .modifier(experience.getModifier())
                .createdAt(experience.getCreatedAt())
                .lastModifiedAt(experience.getLastModifiedAt());

        // Add character sheet ID if present
        if (experience.getCharacterSheet() != null) {
            builder.characterSheetId(experience.getCharacterSheet().getId());
        }

        // Add companion ID if present
        if (experience.getCompanion() != null) {
            builder.companionId(experience.getCompanion().getId());
        }

        // Expand character sheet if requested
        if (ExpandUtil.shouldExpand(expand, "characterSheet") && experience.getCharacterSheet() != null) {
            CharacterSheet sheet = experience.getCharacterSheet();
            builder.characterSheet(CharacterSheetResponse.builder()
                    .id(sheet.getId())
                    .name(sheet.getName())
                    .pronouns(sheet.getPronouns())
                    .level(sheet.getLevel())
                    .ownerId(sheet.getOwner().getId())
                    .createdAt(sheet.getCreatedAt())
                    .lastModifiedAt(sheet.getLastModifiedAt())
                    .deletedAt(sheet.getDeletedAt())
                    .build());
        }

        // Expand companion if requested. A soft-deleted companion is excluded here the same way
        // CompanionService.findActiveCompanionOrThrow excludes it from a direct GET -- otherwise
        // its name, stats and Experience-adjacent data would be readable through this expansion
        // even though it 404s everywhere else.
        if (ExpandUtil.shouldExpand(expand, "companion") && experience.getCompanion() != null
                && !experience.getCompanion().isDeleted()) {
            Companion comp = experience.getCompanion();
            builder.companion(com.aboff.core.model.dto.dh.response.CompanionResponse.builder()
                    .id(comp.getId())
                    .characterSheetId(comp.getCharacterSheet().getId())
                    .name(comp.getName())
                    .description(comp.getDescription())
                    .evasion(comp.getBaseEvasion())
                    .attackName(comp.getAttackName())
                    .attackRange(comp.getBaseAttackRange())
                    .damageDice(comp.getBaseDamageDice())
                    .stressMax(comp.getBaseStressMax())
                    .stressMarked(comp.getStressMarked())
                    .createdAt(comp.getCreatedAt())
                    .lastModifiedAt(comp.getLastModifiedAt())
                    .build());
        }

        // Expand created by user if requested
        if (ExpandUtil.shouldExpand(expand, "createdBy")) {
            User user = experience.getCreatedBy();
            builder.createdBy(UserResponse.builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .email(user.getEmail())
                    .avatarUrl(user.getAvatarUrl())
                    .timezone(user.getTimezone())
                    .createdAt(user.getCreatedAt())
                    .lastModifiedAt(user.getLastModifiedAt())
                    .build());
        }

        return builder.build();
    }
}
