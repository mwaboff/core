package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.EncounterRunAdversaryCondition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

/**
 * Repository for {@link EncounterRunAdversaryCondition} entities.
 */
@Repository
public interface EncounterRunAdversaryConditionRepository extends JpaRepository<EncounterRunAdversaryCondition, Long> {

    /**
     * Finds the conditions on every adversary of the given runs, oldest first, in one query.
     *
     * @param runIds The run IDs
     * @return The conditions, each with its catalogue condition loaded
     */
    @Query("SELECT c FROM EncounterRunAdversaryCondition c "
            + "LEFT JOIN FETCH c.condition "
            + "WHERE c.encounterRunAdversary.encounterRun.id IN :runIds "
            + "ORDER BY c.id")
    List<EncounterRunAdversaryCondition> findByRunIds(@Param("runIds") Collection<Long> runIds);

    /**
     * Finds the conditions on one adversary in a fight.
     *
     * @param instanceId The run adversary ID
     * @return Its conditions
     */
    List<EncounterRunAdversaryCondition> findByEncounterRunAdversaryId(Long instanceId);

    /**
     * Deletes a condition if it is on the given adversary.
     *
     * @param id The ID of the condition on the adversary
     * @param instanceId The run adversary ID
     * @return How many were deleted, 0 or 1
     */
    long deleteByIdAndEncounterRunAdversaryId(Long id, Long instanceId);
}
