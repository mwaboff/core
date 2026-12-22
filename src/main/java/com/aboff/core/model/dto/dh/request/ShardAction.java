package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One clickable chip, or always-on passive block, on a {@link ShardFeature}. Mirrors the
 * {@code feature_action} object in {@code shard.schema.json} field-for-field, deserializing
 * straight into the existing house enums since the contract's vocabularies were written to
 * match them exactly.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardAction {

    @NotNull(message = "display_order is required")
    private Integer displayOrder;

    @Size(max = 100, message = "label must be at most 100 characters")
    private String label;

    @NotNull(message = "action_type is required")
    private FeatureActionType actionType;

    private String trigger;

    private ResetCadence resetCadence;

    private Integer usesMax;

    private String usesMaxExpression;

    private String expiresOn;

    private UseGate consumesUseOn;

    @Builder.Default
    private Boolean requiresGm = false;

    @Builder.Default
    private Boolean vaultOnUse = false;

    @Valid
    private ShardSynergyGate synergyGate;

    private String notes;

    @Valid
    private List<ShardActionStep> steps;

    /**
     * Mirrors the table's CHECK constraint, so a dry run rejects what the write would.
     *
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "uses_max and uses_max_expression are mutually exclusive")
    public boolean isUsesMaxExclusive() {
        return usesMax == null || usesMaxExpression == null;
    }

    /**
     * Mirrors the table's CHECK constraint, so a dry run rejects what the write would.
     *
     * @return false if {@code consumes_use_on} is set without a use cap
     */
    @AssertTrue(message = "consumes_use_on requires uses_max or uses_max_expression")
    public boolean isConsumesUseOnCapped() {
        return consumesUseOn == null || usesMax != null || usesMaxExpression != null;
    }
}
