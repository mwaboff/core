package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.Aggregation;
import com.aboff.core.model.enums.DamageScale;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * A single ordered effect inside a {@link ShardAction}. Mirrors the {@code feature_action_step}
 * object in {@code shard.schema.json} field-for-field; which fields are meaningful depends on
 * {@link #stepType}, exactly as on {@code FeatureActionStep} itself.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardActionStep {

    @NotNull(message = "display_order is required")
    private Integer displayOrder;

    @NotNull(message = "step_type is required")
    private FeatureStepType stepType;

    @NotNull(message = "renders_chip is required")
    private Boolean rendersChip;

    @Builder.Default
    private Boolean repeatable = false;

    private String resource;
    private Integer amount;
    private String amountExpression;

    private StepActor payer;
    private StepActor roller;

    private RollType rollType;
    private Trait trait;
    private Integer difficulty;

    @Valid
    private ShardDamage damage;
    private DamageScale damageScale;
    private Aggregation aggregation;

    private String conditionApplied;
    @Builder.Default
    private Boolean isTemporary = false;
    private String substitutesFor;
    private Range range;

    @Valid
    private ShardModifier modifier;

    @Valid
    private List<ShardMaterial> materials;

    private String choiceGroup;
    private String choiceOption;
    private Integer choicePicks;
    private String choicePicksExpression;
    @Builder.Default
    private Boolean choiceAllowRepeats = true;

    private String text;
}
