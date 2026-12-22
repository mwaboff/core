package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * Entity representing one line of a {@code CRAFT}-type {@link FeatureActionStep}'s material
 * bill. A repeating child row, because a single resource/amount pair on the step cannot express
 * a cost made of several materials.
 */
@Entity
@Table(name = "feature_action_step_materials")
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionStepMaterial extends BaseEntity {

    /**
     * The CRAFT step this material line belongs to.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feature_action_step_id", nullable = false)
    private FeatureActionStep step;

    /**
     * Render order among this bill's material lines, ascending, starting at 0.
     */
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    /**
     * The material's pool, SCREAMING_SNAKE_CASE, from the open {@code resource} vocabulary.
     */
    @Column(length = 50)
    private String resource;

    /**
     * How many units of that material the bill calls for.
     */
    @Column(nullable = false)
    private Integer amount;

    /**
     * The material's name where {@link #resource} cannot carry it.
     */
    @Column(columnDefinition = "TEXT")
    private String text;
}
