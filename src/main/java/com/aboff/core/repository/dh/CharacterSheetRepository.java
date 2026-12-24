package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.CharacterSheet;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository for CharacterSheet entity operations.
 * <p>
 * Provides data access methods for character sheets including queries for
 * finding sheets by owner, retrieving active (non-deleted) sheets, and
 * managing character data.
 * </p>
 */
@Repository
public interface CharacterSheetRepository extends JpaRepository<CharacterSheet, Long> {

    /**
     * Finds all character sheets owned by a specific user.
     * <p>
     * This includes both active and soft-deleted character sheets.
     * Use {@link #findByOwnerIdAndDeletedAtIsNull(Long)} to retrieve only active sheets.
     * </p>
     *
     * @param ownerId the ID of the user who owns the character sheets
     * @return list of character sheets owned by the user
     */
    List<CharacterSheet> findByOwnerId(Long ownerId);

    /**
     * Finds all active (non-deleted) character sheets owned by a specific user.
     * <p>
     * Only returns character sheets where deletedAt is null, excluding any
     * soft-deleted or retired characters.
     * </p>
     *
     * @param ownerId the ID of the user who owns the character sheets
     * @return list of active character sheets owned by the user
     */
    List<CharacterSheet> findByOwnerIdAndDeletedAtIsNull(Long ownerId);

    /**
     * Finds a character sheet by ID only if it is not deleted.
     *
     * @param id the ID of the character sheet
     * @return the character sheet if found and not deleted
     */
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.id = :id AND cs.deletedAt IS NULL")
    Optional<CharacterSheet> findActiveById(Long id);

    /**
     * Finds an active character sheet and locks its row until the transaction ends, so that other
     * callers wait for it.
     * <p>
     * Every change to a sheet, or to something that belongs to it such as an Experience or a
     * companion, starts with this method or one of the {@code ...ForUpdate} methods below. Call it
     * before anything else loads the sheet or the thing to change: what is already loaded keeps its
     * old values, and saving it would undo the change this method waited for.
     * </p>
     *
     * @param id the ID of the character sheet
     * @return the character sheet if found and not deleted
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.id = :id AND cs.deletedAt IS NULL")
    Optional<CharacterSheet> findActiveByIdForUpdate(@Param("id") Long id);

    /**
     * Finds and locks the active character sheet a companion belongs to, like
     * {@link #findActiveByIdForUpdate}.
     *
     * @param companionId the ID of the companion, which may be soft-deleted
     * @return the character sheet if the companion exists and its sheet is not deleted
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.deletedAt IS NULL AND cs.id = " +
           "(SELECT c.characterSheet.id FROM Companion c WHERE c.id = :companionId)")
    Optional<CharacterSheet> findActiveByCompanionIdForUpdate(@Param("companionId") Long companionId);

    /**
     * Finds and locks the active character sheet an Experience belongs to, directly or through a
     * companion, like {@link #findActiveByIdForUpdate}.
     *
     * @param experienceId the ID of the Experience
     * @return the character sheet if the Experience exists and its sheet is not deleted
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.deletedAt IS NULL AND cs.id = " +
           "(SELECT COALESCE(e.characterSheet.id, c.characterSheet.id) FROM Experience e " +
           "LEFT JOIN e.companion c WHERE e.id = :experienceId)")
    Optional<CharacterSheet> findActiveByExperienceIdForUpdate(@Param("experienceId") Long experienceId);

    /**
     * Finds and locks the active character sheet a condition instance is attached to, like
     * {@link #findActiveByIdForUpdate}.
     *
     * @param conditionInstanceId the ID of the condition instance
     * @return the character sheet if the condition instance exists and its sheet is not deleted
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.deletedAt IS NULL AND cs.id = " +
           "(SELECT csc.characterSheet.id FROM CharacterSheetCondition csc WHERE csc.id = :conditionInstanceId)")
    Optional<CharacterSheet> findActiveByConditionInstanceIdForUpdate(
            @Param("conditionInstanceId") Long conditionInstanceId);

    /**
     * Finds all active (non-deleted) character sheets.
     *
     * @return list of all active character sheets
     */
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.deletedAt IS NULL")
    List<CharacterSheet> findAllActive();

    /**
     * Finds character sheets by name (case-insensitive partial match).
     * <p>
     * Only returns active character sheets. Useful for searching characters
     * by name across the system.
     * </p>
     *
     * @param name the name to search for (partial match supported)
     * @return list of character sheets matching the name
     */
    @Query("SELECT cs FROM CharacterSheet cs WHERE LOWER(cs.name) LIKE LOWER(CONCAT('%', CAST(:name AS string), '%')) AND cs.deletedAt IS NULL")
    List<CharacterSheet> findByNameContainingIgnoreCaseAndDeletedAtIsNull(String name);

    /**
     * Counts the number of active character sheets owned by a specific user.
     *
     * @param ownerId the ID of the user
     * @return the count of active character sheets
     */
    @Query("SELECT COUNT(cs) FROM CharacterSheet cs WHERE cs.owner.id = :ownerId AND cs.deletedAt IS NULL")
    Long countActiveByOwnerId(Long ownerId);

    /**
     * Finds all active character sheets with optional filters.
     * <p>
     * Supports filtering by owner ID, name (case-insensitive partial match), and level range.
     * All filter parameters are optional - null values are ignored.
     * </p>
     *
     * @param ownerId the owner ID to filter by (optional)
     * @param name the name to search for with partial match (optional)
     * @param minLevel the minimum level (optional)
     * @param maxLevel the maximum level (optional)
     * @param pageable pagination information
     * @return paginated list of character sheets matching the filters
     */
    @Query("SELECT cs FROM CharacterSheet cs WHERE cs.deletedAt IS NULL AND " +
           "(:ownerId IS NULL OR cs.owner.id = :ownerId) AND " +
           "(:name IS NULL OR LOWER(cs.name) LIKE LOWER(CONCAT('%', CAST(:name AS string), '%'))) AND " +
           "(:minLevel IS NULL OR cs.level >= :minLevel) AND " +
           "(:maxLevel IS NULL OR cs.level <= :maxLevel)")
    Page<CharacterSheet> findActiveWithFilters(
            @Param("ownerId") Long ownerId,
            @Param("name") String name,
            @Param("minLevel") Integer minLevel,
            @Param("maxLevel") Integer maxLevel,
            Pageable pageable);

    /**
     * Finds character sheets by ID with their transformation card eagerly fetched.
     * <p>
     * Used to initialize the lazy {@code transformationCard} association for a whole batch of
     * sheets in a single query, avoiding one query per sheet when building campaign character
     * summaries.
     * </p>
     *
     * @param ids the character sheet IDs to load
     * @return the matching character sheets with their transformation card loaded
     */
    @Query("SELECT cs FROM CharacterSheet cs LEFT JOIN FETCH cs.transformationCard WHERE cs.id IN :ids")
    List<CharacterSheet> findAllByIdInWithTransformationCard(@Param("ids") Collection<Long> ids);
}
