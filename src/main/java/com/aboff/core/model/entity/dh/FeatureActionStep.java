package com.aboff.core.model.entity.dh;

import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.BaseEntity;
import com.aboff.core.model.enums.Aggregation;
import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.aboff.core.model.enums.DamageScale;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/**
 * Entity representing one row of the {@code feature_action_steps} table: a single ordered effect
 * inside a {@link FeatureAction}.
 * <p>
 * Mirrors the {@code feature_action_step} object in the Feature Actions encoding contract
 * ({@code .research/feature-actions/contract/shard.schema.json}). Which fields are meaningful
 * depends on {@link #stepType} -- see the contract's per-step-type gloss for the authoritative
 * mapping.
 * </p>
 * <p>
 * The embedded {@link #damage} payload reuses {@link DamageRoll} exactly as the existing
 * {@code Weapon}/{@code Adversary}/{@code Beastform} entities do, with {@code diceType} and
 * {@code damageType} overridden to nullable (contract 1.4.0: an untyped or non-damage die must
 * be encodable) and every column prefixed {@code damage_} so it cannot collide with this step's
 * own, separate {@code modifier} payload for {@code MODIFY_STAT} steps. {@link #modifier}
 * is NOT a foreign key to {@code feature_modifiers}: that table's {@code value} column is
 * non-nullable and it carries no expression or condition columns, neither of which a shared,
 * globally-deduplicated modifier table can hold without changing its semantics for every other
 * caller. The modifier is therefore embedded directly on the step, matching how the contract
 * already embeds the step's damage and materials.
 * </p>
 */
@Entity
@Table(name = "feature_action_steps")
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionStep extends BaseEntity {

    /**
     * The action this step belongs to.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feature_action_id", nullable = false)
    private FeatureAction featureAction;

    /**
     * Execution order within the action, ascending, starting at 0. Sorted application-side, not
     * via {@code @OrderColumn}, matching house convention.
     */
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    /**
     * What this step does. Drives which of the other fields are meaningful.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "step_type", nullable = false, length = 30)
    private FeatureStepType stepType;

    /**
     * True only when the actor themselves performs the operation -- they make the roll
     * ({@code roller = SELF} on a {@code ROLL}/{@code DAMAGE} step) or they bear the cost
     * ({@code payer = SELF} elsewhere). False renders as a non-interactive informational tag,
     * never a disabled button.
     */
    @Column(name = "renders_chip", nullable = false)
    private Boolean rendersChip;

    /**
     * True when the actor may apply this step more than once within a single resolution of its
     * action, each press taking its full cost and effect (e.g. "spend an additional Hope for
     * each creature").
     */
    @Column(nullable = false)
    @Builder.Default
    private Boolean repeatable = false;

    /**
     * Which pool is spent, gained or cleared. Open vocabulary -- deliberately a plain string,
     * not a CHECK-constrained enum, since cards mint their own pools (Rally Die, Prayer Dice,
     * token pools).
     */
    @Column(length = 50)
    private String resource;

    /**
     * How much of {@link #resource}, as a static integer. Mutually exclusive with
     * {@link #amountExpression} -- set exactly one of the pair, or neither if the step has no
     * amount.
     */
    private Integer amount;

    /**
     * A verbatim expression for an amount that is not a static integer -- an X-valued spend, a
     * stat-derived amount, or a dice formula (there is no separate dice object on a non-damage
     * step). Set instead of {@link #amount}, never alongside it.
     */
    @Column(name = "amount_expression", columnDefinition = "TEXT")
    private String amountExpression;

    /**
     * Who bears the effect -- spends the resource, receives the condition, takes the damage.
     * Not who rolls; see {@link #roller}. Null on step types that transfer nothing ({@code ROLL},
     * {@code NARRATIVE}, {@code SUMMON}, {@code GRANT_SPOTLIGHT}, {@code NEGATE_EFFECT},
     * {@code RECLASSIFY_OUTCOME}).
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private StepActor payer;

    /**
     * Who makes the roll. Set on both {@code ROLL} and {@code DAMAGE} steps; null on steps that
     * involve no roll. A separate field from {@link #payer} -- e.g. a caster rolls damage that
     * lands on a target.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private StepActor roller;

    /**
     * Which kind of roll a {@code ROLL} step calls for. Null on non-{@code ROLL} steps.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "roll_type", length = 20)
    private RollType rollType;

    /**
     * The trait this roll uses, set wherever the book prints a trait for the roll -- not only
     * when {@link #rollType} is {@code TRAIT}. Left null for {@code SPELLCAST}, whose trait comes
     * from the subclass rather than the card.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Trait trait;

    /**
     * The DC a roll is made against. Information recorded on the step, not machinery the chip
     * adjudicates against. Null when the roll has no printed difficulty.
     */
    private Integer difficulty;

    /**
     * The embedded dice payload for a {@code DAMAGE} step, or a {@code ROLL} step with
     * {@code rollType = FLAT}. Null on every other step type. Reuses {@link DamageRoll} with
     * nullable {@code diceType}/{@code damageType} and every column prefixed {@code damage_}.
     */
    @Embedded
    @AttributeOverrides({
        @AttributeOverride(name = "diceCount", column = @Column(name = "damage_dice_count")),
        @AttributeOverride(name = "diceType", column = @Column(name = "damage_dice_type", length = 10, nullable = true)),
        @AttributeOverride(name = "modifier", column = @Column(name = "damage_modifier")),
        @AttributeOverride(name = "damageType", column = @Column(name = "damage_type", length = 20, nullable = true))
    })
    private DamageRoll damage;

    /**
     * A verbatim expression for a dice count that is neither a literal nor Proficiency (e.g. "a
     * number of d10s equal to the tokens you spent"). Set instead of {@code damage.diceCount},
     * never alongside it. Kept as a sibling column rather than widening the shared
     * {@link DamageRoll} embeddable, since {@code Weapon}/{@code Adversary}/{@code Beastform}
     * have no use for it.
     */
    @Column(name = "damage_dice_count_expression", columnDefinition = "TEXT")
    private String damageDiceCountExpression;

    /**
     * A verbatim expression for a flat, whole-roll addend that is not a static integer (e.g. "2
     * x the number of Stress marked"). Set instead of {@code damage.modifier}, never alongside
     * it. See {@link #damageDiceCountExpression} for why this is a sibling column rather than
     * part of the embedded {@link DamageRoll}.
     */
    @Column(name = "damage_modifier_expression", columnDefinition = "TEXT")
    private String damageModifierExpression;

    /**
     * Whether this step's damage lands in full or halved. Null means full.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "damage_scale", length = 10)
    private DamageScale damageScale;

    /**
     * How the dice of a pool held by this step combine into a single value. Null means the
     * ordinary sum.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private Aggregation aggregation;

    /**
     * The condition an {@code APPLY_CONDITION} step applies, SCREAMING_SNAKE_CASE. Open
     * vocabulary by rule, not convenience -- only HIDDEN, RESTRAINED and VULNERABLE are official;
     * everything else is a card-local condition detailed in its own feature text.
     */
    @Column(name = "condition_applied", length = 50)
    private String conditionApplied;

    /**
     * True when the rules say "temporarily", set from the printed word rather than a judgement
     * about duration.
     */
    @Column(name = "is_temporary", nullable = false)
    @Builder.Default
    private Boolean isTemporary = false;

    /**
     * Cost substitution -- names the cost this step replaces, verbatim (e.g. "spend a Hope
     * instead of marking an Armor Slot").
     */
    @Column(name = "substitutes_for", columnDefinition = "TEXT")
    private String substitutesFor;

    /**
     * The range band this step operates at. There is no separate area vocabulary -- an area is
     * this band plus an origin described in {@link #text}. Note the contract deliberately
     * excludes the wider {@link Range#OUT_OF_RANGE}, a weapon-table-only concept, from step data.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Range range;

    /**
     * Which stat a {@code MODIFY_STAT} step's modifier acts on. Null on every other step type.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_target", length = 30)
    private ModifierTarget modifierTarget;

    /**
     * How {@link #modifierValue}/{@link #modifierValueExpression} combines with the base stat.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_operation", length = 10)
    private ModifierOperation modifierOperation;

    /**
     * The modifier's integer operand. Mutually exclusive with {@link #modifierValueExpression} --
     * set exactly one of the pair.
     */
    @Column(name = "modifier_value")
    private Integer modifierValue;

    /**
     * A verbatim expression for a modifier operand that is not a fixed integer (e.g. "half your
     * Agility"). Set instead of {@link #modifierValue}, never alongside it.
     */
    @Column(name = "modifier_value_expression", columnDefinition = "TEXT")
    private String modifierValueExpression;

    /**
     * The persistent character state {@link #modifierConditionComparator} compares against
     * {@link #modifierConditionValue}, gating when a standing modifier is live. Null means the
     * modifier is unconditionally live whenever its action's duration says it is. All three
     * condition columns are set together or not at all.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_condition_stat", length = 30)
    private ConditionStat modifierConditionStat;

    /**
     * How {@link #modifierConditionStat} is compared against {@link #modifierConditionValue}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_condition_comparator", length = 5)
    private ConditionComparator modifierConditionComparator;

    /**
     * The integer {@link #modifierConditionStat} is compared against.
     */
    @Column(name = "modifier_condition_value")
    private Integer modifierConditionValue;

    /**
     * Identifies the menu a {@code choose N of the following} step belongs to. Every step
     * belonging to one menu carries the same key.
     */
    @Column(name = "choice_group", length = 100)
    private String choiceGroup;

    /**
     * Identifies one option within {@link #choiceGroup}. Steps sharing both the group and the
     * option are one multi-step option; steps sharing only the group are different options.
     */
    @Column(name = "choice_option", length = 100)
    private String choiceOption;

    /**
     * How many options must be picked from {@link #choiceGroup}. Set on every step of the group.
     * Mutually exclusive with {@link #choicePicksExpression}.
     */
    @Column(name = "choice_picks")
    private Integer choicePicks;

    /**
     * A verbatim expression for a pick count that is not static (e.g. "choose one option per
     * Hope spent"). Set instead of {@link #choicePicks}, never alongside it.
     */
    @Column(name = "choice_picks_expression", columnDefinition = "TEXT")
    private String choicePicksExpression;

    /**
     * Whether the same {@link #choiceOption} may be picked more than once. Defaults to true,
     * since most printed menus do not say otherwise.
     */
    @Column(name = "choice_allow_repeats", nullable = false)
    @Builder.Default
    private Boolean choiceAllowRepeats = true;

    /**
     * The verbatim prose of a {@code NARRATIVE} step, and the prose residue of any other step --
     * an area's origin, a card-local condition's defining sentence, a printed precondition. Note
     * an environment's GM prompt does NOT live here: it belongs on the parent {@link Feature}.
     */
    @Column(columnDefinition = "TEXT")
    private String text;
}
