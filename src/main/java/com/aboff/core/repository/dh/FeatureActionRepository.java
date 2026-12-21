package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.FeatureAction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for managing FeatureAction entities.
 */
@Repository
public interface FeatureActionRepository extends JpaRepository<FeatureAction, Long> {

    /**
     * Finds all non-deleted actions belonging to a feature, in render order.
     *
     * @param featureId The owning feature's ID
     * @return The feature's actions ordered by {@code displayOrder} ascending
     */
    @Query("SELECT a FROM FeatureAction a WHERE a.feature.id = :featureId AND a.deletedAt IS NULL " +
           "ORDER BY a.displayOrder ASC")
    List<FeatureAction> findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(@Param("featureId") Long featureId);
}
