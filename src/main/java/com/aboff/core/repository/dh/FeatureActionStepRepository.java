package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.FeatureActionStep;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for managing FeatureActionStep entities.
 */
@Repository
public interface FeatureActionStepRepository extends JpaRepository<FeatureActionStep, Long> {

    /**
     * Finds all steps belonging to any of the given actions, ordered so that each action's own
     * steps stay contiguous and in {@code displayOrder} order.
     * <p>
     * Steps carry no soft-delete of their own -- they cascade-delete with their parent
     * {@code FeatureAction}, so there is no {@code deletedAt} filter here.
     * </p>
     *
     * @param featureActionIds The owning actions' IDs
     * @return The actions' steps ordered by owning action, then by {@code displayOrder} ascending
     */
    @Query("SELECT s FROM FeatureActionStep s WHERE s.featureAction.id IN :featureActionIds " +
           "ORDER BY s.featureAction.id ASC, s.displayOrder ASC")
    List<FeatureActionStep> findByFeatureActionIdInOrderByDisplayOrder(
            @Param("featureActionIds") List<Long> featureActionIds);
}
