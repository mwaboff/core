package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.FeatureAction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Repository for managing FeatureAction entities. Actions are written through
 * {@code Feature.actions}; see {@code FeatureActionWriter}.
 */
@Repository
public interface FeatureActionRepository extends JpaRepository<FeatureAction, Long> {
}
