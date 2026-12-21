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
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Response DTO for one ordered effect inside a {@link FeatureActionResponse}.
 * <p>
 * Mirrors {@link com.aboff.core.model.entity.dh.FeatureActionStep} field-for-field — which
 * fields are meaningful depends on {@link #stepType}; see that entity's javadoc and the Feature
 * Actions encoding contract for the per-step-type gloss. Always included in full on its parent
 * action's {@link FeatureActionResponse#getSteps()} — there is no separate expand for it, since a
 * step has no meaning apart from the action it belongs to.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FeatureActionStepResponse {

    /**
     * Unique identifier for the step.
     */
    private Long id;

    /**
     * Execution order within the action, ascending, starting at 0.
     */
    private Integer displayOrder;

    /**
     * What this step does. Drives which of the other fields are meaningful.
     */
    private FeatureStepType stepType;

    /**
     * True only when the actor themselves performs the operation; false renders as a
     * non-interactive informational tag.
     */
    private Boolean rendersChip;

    /**
     * True when the actor may apply this step more than once within a single resolution.
     */
    private Boolean repeatable;

    /**
     * Which pool is spent, gained or cleared. Open vocabulary.
     */
    private String resource;

    /**
     * How much of {@link #resource}, as a static integer. Mutually exclusive with
     * {@link #amountExpression}.
     */
    private Integer amount;

    /**
     * A verbatim expression for a non-static amount. Set instead of {@link #amount}.
     */
    private String amountExpression;

    /**
     * Who bears the effect. Null on step types that transfer nothing.
     */
    private StepActor payer;

    /**
     * Who makes the roll. Set on {@code ROLL} and {@code DAMAGE} steps.
     */
    private StepActor roller;

    /**
     * Which kind of roll a {@code ROLL} step calls for.
     */
    private RollType rollType;

    /**
     * The trait this roll uses, wherever the book prints one for it.
     */
    private Trait trait;

    /**
     * The DC a roll is made against.
     */
    private Integer difficulty;

    /**
     * The dice count for a {@code DAMAGE} step, or a {@code ROLL} step with
     * {@code rollType = FLAT}. Null (uses proficiency) when {@link #damageDiceCountExpression} is
     * also unset, matching {@code DamageRoll} semantics.
     */
    private Integer damageDiceCount;

    /**
     * A verbatim expression for a dice count that is neither a literal nor Proficiency. Set
     * instead of {@link #damageDiceCount}.
     */
    private String damageDiceCountExpression;

    /**
     * The die type rolled.
     */
    private DiceType damageDiceType;

    /**
     * A flat, whole-roll addend to the dice roll. Mutually exclusive with
     * {@link #damageModifierExpression}.
     */
    private Integer damageModifier;

    /**
     * A verbatim expression for a flat addend that is not a static integer. Set instead of
     * {@link #damageModifier}.
     */
    private String damageModifierExpression;

    /**
     * The type of damage dealt.
     */
    private DamageType damageType;

    /**
     * Whether this step's damage lands in full or halved. Null means full.
     */
    private DamageScale damageScale;

    /**
     * How the dice of a pool held by this step combine into a single value. Null means the
     * ordinary sum.
     */
    private Aggregation aggregation;

    /**
     * The condition an {@code APPLY_CONDITION} step applies, SCREAMING_SNAKE_CASE.
     */
    private String conditionApplied;

    /**
     * True when the rules say "temporarily".
     */
    private Boolean isTemporary;

    /**
     * Cost substitution — names the cost this step replaces, verbatim.
     */
    private String substitutesFor;

    /**
     * The range band this step operates at.
     */
    private Range range;

    /**
     * Which stat a {@code MODIFY_STAT} step's modifier acts on.
     */
    private ModifierTarget modifierTarget;

    /**
     * How {@link #modifierValue}/{@link #modifierValueExpression} combines with the base stat.
     */
    private ModifierOperation modifierOperation;

    /**
     * The modifier's integer operand. Mutually exclusive with {@link #modifierValueExpression}.
     */
    private Integer modifierValue;

    /**
     * A verbatim expression for a non-static modifier operand. Set instead of
     * {@link #modifierValue}.
     */
    private String modifierValueExpression;

    /**
     * The persistent character state {@link #modifierConditionComparator} compares against
     * {@link #modifierConditionValue}. Null means the modifier is unconditionally live.
     */
    private ConditionStat modifierConditionStat;

    /**
     * How {@link #modifierConditionStat} is compared against {@link #modifierConditionValue}.
     */
    private ConditionComparator modifierConditionComparator;

    /**
     * The integer {@link #modifierConditionStat} is compared against.
     */
    private Integer modifierConditionValue;

    /**
     * Identifies the menu a {@code choose N of the following} step belongs to.
     */
    private String choiceGroup;

    /**
     * Identifies one option within {@link #choiceGroup}.
     */
    private String choiceOption;

    /**
     * How many options must be picked from {@link #choiceGroup}. Mutually exclusive with
     * {@link #choicePicksExpression}.
     */
    private Integer choicePicks;

    /**
     * A verbatim expression for a non-static pick count. Set instead of {@link #choicePicks}.
     */
    private String choicePicksExpression;

    /**
     * Whether the same {@link #choiceOption} may be picked more than once.
     */
    private Boolean choiceAllowRepeats;

    /**
     * The verbatim prose of a {@code NARRATIVE} step, and the prose residue of any other step.
     */
    private String text;

    /**
     * This step's material bill, present only on {@code CRAFT} steps. Always included in full —
     * see the class javadoc for why there is no separate expand.
     */
    private List<FeatureActionStepMaterialResponse> materials;

    /**
     * Timestamp when the step was created.
     */
    private LocalDateTime createdAt;

    /**
     * Timestamp when the step was last modified.
     */
    private LocalDateTime lastModifiedAt;
}
