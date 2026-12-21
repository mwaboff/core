package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One named feature on a {@link ShardCard}. Mirrors the {@code feature} object in
 * {@code shard.schema.json}.
 * <p>
 * {@code name} is deliberately NOT modelled here -- per the matching-key facts in
 * {@code .research/feature-actions/DB-CONTENT-DRIFT.md}, roughly 196 of the 230 domain feature
 * rows in the database have a null/blank name, so the shard's feature name cannot be used as a
 * match key. Alignment to a DB {@code features} row is by normalized {@link #description} only.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardFeature {

    /**
     * Verbatim rulebook text of the feature body -- the alignment key. Compared against the
     * database's {@code features.description} after normalization (see
     * {@code FeatureActionImportService#normalizeDescription}).
     */
    @NotBlank(message = "Feature description is required")
    private String description;

    /**
     * The actions this feature grants, in display order. May be empty -- a blocked feature that
     * carries only prose residue still produces an entry here (per the contract, a blocked
     * feature emits a single {@code requires_gm} action with a NARRATIVE step), and an
     * empty actions list means "delete this feature's existing actions and write nothing back".
     */
    @Valid
    private List<ShardAction> actions;
}
