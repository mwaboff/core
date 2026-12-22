package com.aboff.core.model.dto.dh.response;

import com.aboff.core.model.enums.Aggregation;
import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.aboff.core.model.enums.DamageScale;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.ModifierValueSource;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One step of a {@link FeatureActionResponse}. Which fields are set depends on
 * {@link #stepType}; see {@code FeatureActionStep} for what each one means.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FeatureActionStepResponse {

    private Long id;

    private FeatureStepType stepType;

    private Boolean rendersChip;

    private Boolean repeatable;

    private String resource;

    private Integer amount;

    private String amountExpression;

    private StepActor payer;

    private StepActor roller;

    private RollType rollType;

    private Trait trait;

    private Integer difficulty;

    private Damage damage;

    private DamageScale damageScale;

    private Aggregation aggregation;

    private String conditionApplied;

    private Boolean isTemporary;

    private String substitutesFor;

    private Range range;

    private Modifier modifier;

    private String choiceGroup;

    private String choiceOption;

    private Integer choicePicks;

    private String choicePicksExpression;

    private Boolean choiceAllowRepeats;

    /** Admin responses only. */
    private String text;

    /** Set on {@code CRAFT} steps only. */
    private List<Material> materials;

    /**
     * The dice of a {@code DAMAGE} step or a {@code FLAT} roll. With neither
     * {@code diceCount} nor {@code diceCountExpression}, the count is the character's
     * Proficiency.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Damage {
        private Integer diceCount;
        private String diceCountExpression;
        private DiceType diceType;
        private Integer modifier;
        private String modifierExpression;
        private DamageType damageType;
    }

    /**
     * The stat change of a {@code MODIFY_STAT} step. Exactly one of {@code value} and
     * {@code valueSource} is set.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Modifier {
        private ModifierTarget target;
        private ModifierOperation operation;
        private Integer value;
        private ModifierValueSource valueSource;
        private Condition condition;
    }

    /**
     * The state the character must be in for a {@link Modifier} to count.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Condition {
        private ConditionStat stat;
        private ConditionComparator comparator;
        private Integer value;
    }

    /**
     * One line of a {@code CRAFT} step's material bill.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Material {
        private String resource;
        private Integer amount;
        private String text;
    }
}
