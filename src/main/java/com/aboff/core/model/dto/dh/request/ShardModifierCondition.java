package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * An optional gate on persistent character state, narrowing when a standing
 * {@link ShardModifier} is live. Mirrors the {@code modifier.condition} object in
 * {@code shard.schema.json}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardModifierCondition {

    @NotNull(message = "modifier.condition.stat is required")
    private ConditionStat stat;

    @NotNull(message = "modifier.condition.comparator is required")
    private ConditionComparator comparator;

    @NotNull(message = "modifier.condition.value is required")
    private Integer value;
}
