package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.EncounterRunAdversary;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository for {@link EncounterRunAdversary} entities.
 * <p>
 * Listing an encounter run's instances goes through {@code EncounterRun.getEncounterRunAdversaries()}
 * rather than a query here (mirroring {@code Encounter}/{@code EncounterAdversary}); this
 * repository exists for direct by-id lookups when applying a PATCH to a single instance.
 * </p>
 */
@Repository
public interface EncounterRunAdversaryRepository extends JpaRepository<EncounterRunAdversary, Long> {

    /**
     * Finds a run adversary and locks its row until the transaction ends, so that two saves to the
     * same adversary take turns.
     * <p>
     * This must be the first time the request loads the row. If the row was loaded earlier,
     * Hibernate locks it but keeps the values it read then, and saving those would undo the other
     * request's change.
     * </p>
     *
     * @param id The run adversary ID
     * @return The run adversary, if found
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM EncounterRunAdversary a WHERE a.id = :id")
    Optional<EncounterRunAdversary> findByIdForUpdate(@Param("id") Long id);

    /**
     * Finds every adversary of a run and locks their rows until the transaction ends. As with
     * {@link #findByIdForUpdate}, this must be the first time the request loads them.
     *
     * @param runId The run ID
     * @return The run's adversaries
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM EncounterRunAdversary a WHERE a.encounterRun.id = :runId ORDER BY a.id")
    List<EncounterRunAdversary> findByRunIdForUpdate(@Param("runId") Long runId);
}
