package com.aboff.core.model.dto.dh.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Response DTO for one line of a {@code CRAFT} step's material bill.
 * <p>
 * Mirrors {@link com.aboff.core.model.entity.dh.FeatureActionStepMaterial}. Always included in
 * full on its parent {@link FeatureActionStepResponse#getMaterials()} — there is no separate
 * expand for it, since a material line has no meaning apart from the step it bills.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FeatureActionStepMaterialResponse {

    /**
     * Unique identifier for the material line.
     */
    private Long id;

    /**
     * Render order among this bill's material lines, ascending, starting at 0.
     */
    private Integer displayOrder;

    /**
     * The material's pool, from the open {@code resource} vocabulary. Null when the material is
     * identified only by {@link #text}.
     */
    private String resource;

    /**
     * How many units of the material the bill calls for.
     */
    private Integer amount;

    /**
     * The material's printed name where {@link #resource} cannot carry it.
     */
    private String text;

    /**
     * Timestamp when the material line was created.
     */
    private LocalDateTime createdAt;

    /**
     * Timestamp when the material line was last modified.
     */
    private LocalDateTime lastModifiedAt;
}
