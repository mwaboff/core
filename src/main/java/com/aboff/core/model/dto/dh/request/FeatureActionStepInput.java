package com.aboff.core.model.dto.dh.request;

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
import com.aboff.core.util.BlankToNull;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;

/**
 * One step of a {@link FeatureActionInput}. Its place in the list is its order. See
 * {@code FeatureActionStep} for what each field means, and {@link RequiredStepFields} for which
 * ones each step type needs. Blank text counts as missing.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@RequiredStepFields
public class FeatureActionStepInput {

    @NotNull(message = "stepType is required")
    private FeatureStepType stepType;

    @NotNull(message = "rendersChip is required")
    private Boolean rendersChip;

    private Boolean repeatable;

    @Size(max = 50, message = "resource must be at most 50 characters")
    @JsonDeserialize(converter = BlankToNull.class)
    private String resource;

    @Positive(message = "amount must be at least 1")
    private Integer amount;

    @JsonDeserialize(converter = BlankToNull.class)
    private String amountExpression;

    private StepActor payer;

    private StepActor roller;

    private RollType rollType;

    private Trait trait;

    private Integer difficulty;

    @Valid
    private Damage damage;

    private DamageScale damageScale;

    private Aggregation aggregation;

    @Size(max = 50, message = "conditionApplied must be at most 50 characters")
    @JsonDeserialize(converter = BlankToNull.class)
    private String conditionApplied;

    private Boolean isTemporary;

    @JsonDeserialize(converter = BlankToNull.class)
    private String substitutesFor;

    private Range range;

    @Valid
    private Modifier modifier;

    @Size(max = 100, message = "choiceGroup must be at most 100 characters")
    @JsonDeserialize(converter = BlankToNull.class)
    private String choiceGroup;

    @Size(max = 100, message = "choiceOption must be at most 100 characters")
    @JsonDeserialize(converter = BlankToNull.class)
    private String choiceOption;

    @Positive(message = "choicePicks must be at least 1")
    private Integer choicePicks;

    @JsonDeserialize(converter = BlankToNull.class)
    private String choicePicksExpression;

    /** Null means true. */
    private Boolean choiceAllowRepeats;

    @JsonDeserialize(converter = BlankToNull.class)
    private String text;

    @Valid
    private List<@NotNull(message = "must not be null") Material> materials;

    /**
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "amount and amountExpression are mutually exclusive")
    public boolean isAmountExclusive() {
        return amount == null || amountExpression == null;
    }

    /**
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "choicePicks and choicePicksExpression are mutually exclusive")
    public boolean isChoicePicksExclusive() {
        return choicePicks == null || choicePicksExpression == null;
    }

    /**
     * @return false if the range is the weapon-only {@code OUT_OF_RANGE}
     */
    @AssertTrue(message = "range OUT_OF_RANGE is not valid on a step")
    public boolean isRangeAllowed() {
        return range != Range.OUT_OF_RANGE;
    }

    /**
     * The dice of a {@code DAMAGE} step or a {@code FLAT} roll. With neither
     * {@code diceCount} nor {@code diceCountExpression}, the count is the character's
     * Proficiency.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Damage {

        @Positive(message = "damage.diceCount must be at least 1")
        private Integer diceCount;

        @JsonDeserialize(converter = BlankToNull.class)
        private String diceCountExpression;

        @NotNull(message = "damage.diceType is required")
        private DiceType diceType;

        private Integer modifier;

        @JsonDeserialize(converter = BlankToNull.class)
        private String modifierExpression;

        private DamageType damageType;

        /**
         * @return false if both halves of the pair are set
         */
        @AssertTrue(message = "damage.diceCount and damage.diceCountExpression are mutually exclusive")
        public boolean isDiceCountExclusive() {
            return diceCount == null || diceCountExpression == null;
        }

        /**
         * @return false if both halves of the pair are set
         */
        @AssertTrue(message = "damage.modifier and damage.modifierExpression are mutually exclusive")
        public boolean isModifierExclusive() {
            return modifier == null || modifierExpression == null;
        }
    }

    /**
     * The stat change of a {@code MODIFY_STAT} step.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Modifier {

        @NotNull(message = "modifier.target is required")
        private ModifierTarget target;

        @NotNull(message = "modifier.operation is required")
        private ModifierOperation operation;

        private Integer value;

        private ModifierValueSource valueSource;

        @Valid
        private Condition condition;

        /**
         * @return false unless exactly one of the pair is set
         */
        @AssertTrue(message = "exactly one of modifier.value and modifier.valueSource is required")
        public boolean isValueExclusive() {
            return (value == null) != (valueSource == null);
        }
    }

    /**
     * The state the character must be in for a {@link Modifier} to count.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Condition {

        @NotNull(message = "modifier.condition.stat is required")
        private ConditionStat stat;

        @NotNull(message = "modifier.condition.comparator is required")
        private ConditionComparator comparator;

        @NotNull(message = "modifier.condition.value is required")
        private Integer value;
    }

    /**
     * One line of a {@code CRAFT} step's material bill.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Material {

        @Size(max = 50, message = "material.resource must be at most 50 characters")
        @JsonDeserialize(converter = BlankToNull.class)
        private String resource;

        @NotNull(message = "material.amount is required")
        @Positive(message = "material.amount must be at least 1")
        private Integer amount;

        @JsonDeserialize(converter = BlankToNull.class)
        private String text;
    }
}
