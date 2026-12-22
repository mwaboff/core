package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The structured stat modifier for a MODIFY_STAT step. Mirrors the {@code modifier} object in
 * {@code shard.schema.json}, which reuses the existing {@code FeatureModifier} shape
 * (target x operation x value), embedded here rather than FK'd -- see
 * {@code FeatureActionStep}'s class javadoc for why.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardModifier {

    @NotNull(message = "modifier.target is required")
    private ModifierTarget target;

    @NotNull(message = "modifier.operation is required")
    private ModifierOperation operation;

    /** Mutually exclusive with {@link #valueExpression} -- exactly one of the pair is set. */
    private Integer value;

    private String valueExpression;

    @Valid
    private ShardModifierCondition condition;

    /**
     * Mirrors the table's CHECK constraint, so a dry run rejects what the write would.
     *
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "modifier.value and modifier.value_expression are mutually exclusive")
    public boolean isValueExclusive() {
        return value == null || valueExpression == null;
    }
}
