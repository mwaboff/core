package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.enums.EncounterRunStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link EncounterRun} entities.
 * <p>
 * {@link #findById} and the two list finders eagerly fetch {@code encounter} and
 * {@code encounter.environment}, so that {@code EncounterRunService} can read the encounter's name
 * and {@code environmentId} off every run without an extra query per run. The list finders also
 * fetch the adversaries, for the same reason, and leave out runs of deleted encounters.
 * </p>
 */
@Repository
public interface EncounterRunRepository extends JpaRepository<EncounterRun, Long> {

    /**
     * Finds a run by ID, eagerly fetching its encounter and that encounter's environment.
     * <p>
     * Overrides the inherited {@link JpaRepository#findById} rather than introducing a
     * differently-named method, so every existing caller (and every existing test stub) keeps
     * working unchanged while gaining the eager fetch.
     * </p>
     * <p>
     * Deliberately does not fetch the run's adversaries: see
     * {@link EncounterRunAdversaryRepository#findByIdForUpdate}.
     * </p>
     *
     * @param id The run ID
     * @return The run, if found
     */
    @Override
    @Query("SELECT r FROM EncounterRun r "
            + "LEFT JOIN FETCH r.encounter e "
            + "LEFT JOIN FETCH e.environment "
            + "WHERE r.id = :id")
    Optional<EncounterRun> findById(@Param("id") Long id);

    /**
     * Finds the ID of the encounter a run was started from, without loading the run.
     *
     * @param id The run ID
     * @return The encounter's ID, if the run exists
     */
    @Query("SELECT r.encounter.id FROM EncounterRun r WHERE r.id = :id")
    Optional<Long> findEncounterIdByRunId(@Param("id") Long id);

    /**
     * Finds an encounter's active runs in a campaign, whoever started them.
     *
     * @param encounterId The source encounter's ID
     * @param campaignId The campaign ID the runs are tagged to
     * @return The active runs, newest first
     */
    @Query("SELECT r FROM EncounterRun r "
            + "WHERE r.encounter.id = :encounterId AND r.campaign.id = :campaignId "
            + "AND r.status = com.aboff.core.model.enums.EncounterRunStatus.ACTIVE "
            + "ORDER BY r.createdAt DESC, r.id DESC")
    List<EncounterRun> findActiveInCampaign(
            @Param("encounterId") Long encounterId, @Param("campaignId") Long campaignId);

    /**
     * Finds an encounter's active runs that a user started and that have no campaign.
     *
     * @param encounterId The source encounter's ID
     * @param userId The ID of the user who started the runs
     * @return The active runs, newest first
     */
    @Query("SELECT r FROM EncounterRun r "
            + "WHERE r.encounter.id = :encounterId AND r.startedBy.id = :userId AND r.campaign IS NULL "
            + "AND r.status = com.aboff.core.model.enums.EncounterRunStatus.ACTIVE "
            + "ORDER BY r.createdAt DESC, r.id DESC")
    List<EncounterRun> findActiveStandalone(
            @Param("encounterId") Long encounterId, @Param("userId") Long userId);

    /**
     * Finds the runs started by a user, optionally filtered by status.
     * <p>
     * Backs the "no {@code campaignId}" branch of {@code GET /api/dh/encounter-runs}: a user's
     * own runs, most-recently-started first.
     * </p>
     *
     * @param userId The ID of the user who started the runs
     * @param status The status to filter by, or null to include every status
     * @return The user's runs, newest first
     */
    @Query("SELECT r FROM EncounterRun r "
            + "JOIN FETCH r.encounter e "
            + "LEFT JOIN FETCH e.environment "
            + "LEFT JOIN FETCH r.encounterRunAdversaries a "
            + "LEFT JOIN FETCH a.adversary "
            + "WHERE r.startedBy.id = :userId "
            + "AND e.deletedAt IS NULL "
            + "AND (:status IS NULL OR r.status = :status) "
            + "ORDER BY r.createdAt DESC")
    List<EncounterRun> findByStartedByIdAndOptionalStatus(
            @Param("userId") Long userId, @Param("status") EncounterRunStatus status);

    /**
     * Finds the runs tagged to a campaign, optionally filtered by status.
     * <p>
     * Backs the "with {@code campaignId}" branch of {@code GET /api/dh/encounter-runs}: the GM
     * screen panel's campaign-scoped list.
     * </p>
     *
     * @param campaignId The campaign ID the runs are tagged to
     * @param status The status to filter by, or null to include every status
     * @return The campaign's runs, newest first
     */
    @Query("SELECT r FROM EncounterRun r "
            + "JOIN FETCH r.encounter e "
            + "LEFT JOIN FETCH e.environment "
            + "LEFT JOIN FETCH r.encounterRunAdversaries a "
            + "LEFT JOIN FETCH a.adversary "
            + "WHERE r.campaign.id = :campaignId "
            + "AND e.deletedAt IS NULL "
            + "AND (:status IS NULL OR r.status = :status) "
            + "ORDER BY r.createdAt DESC")
    List<EncounterRun> findByCampaignIdAndOptionalStatus(
            @Param("campaignId") Long campaignId, @Param("status") EncounterRunStatus status);

    /**
     * Finds a source encounter's runs in a given status.
     * <p>
     * Backs {@code EncounterService#deleteEncounter}'s cascade: a soft-deleted encounter must not
     * leave an {@link EncounterRunStatus#ACTIVE} run playable/resumable against it, so that run is
     * discarded in the same transaction. No fetch-join here (unlike the finders above) -- the
     * caller only needs the ids to hard-delete, never the encounter/environment relations.
     * </p>
     *
     * @param encounterId The source encounter's ID
     * @param status The status to match
     * @return The matching runs
     */
    List<EncounterRun> findByEncounter_IdAndStatus(Long encounterId, EncounterRunStatus status);
}
