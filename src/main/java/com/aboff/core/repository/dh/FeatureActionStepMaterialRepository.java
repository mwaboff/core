package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for managing FeatureActionStepMaterial entities.
 */
@Repository
public interface FeatureActionStepMaterialRepository extends JpaRepository<FeatureActionStepMaterial, Long> {

    /**
     * Finds all material lines belonging to any of the given steps, ordered so that each step's
     * own lines stay contiguous and in {@code displayOrder} order.
     *
     * @param stepIds The owning steps' IDs
     * @return The steps' material lines ordered by owning step, then by {@code displayOrder} ascending
     */
    @Query("SELECT m FROM FeatureActionStepMaterial m WHERE m.step.id IN :stepIds " +
           "ORDER BY m.step.id ASC, m.displayOrder ASC")
    List<FeatureActionStepMaterial> findByStepIdInOrderByDisplayOrder(@Param("stepIds") List<Long> stepIds);
}
