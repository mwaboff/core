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
import com.aboff.core.model.enums.ModifierValueSource;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

/**
 * Entity representing one row of the {@code feature_action_steps} table: a single ordered effect
 * inside a {@link FeatureAction}.
 * <p>
 * Which fields are meaningful depends on {@link #stepType}. The fields each type requires are
 * checked on input, by {@code RequiredStepFields}.
 * </p>
 * <p>
 * The embedded {@link #damage} payload reuses {@link DamageRoll} exactly as the existing
 * {@code Weapon}/{@code Adversary}/{@code Beastform} entities do, with {@code diceType} and
 * {@code damageType} overridden to nullable (a step without damage has neither, and a die need
 * not have a damage type) and every column prefixed {@code damage_} so it cannot collide with
 * this step's own {@code modifier_*} columns for {@code MODIFY_STAT} steps. Those columns are
 * not a foreign key to {@code feature_modifiers}: that table's {@code value} column is
 * non-nullable, and it has no value source or condition.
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
     * Execution order within the action, ascending, starting at 0.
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
     * action, each press taking its full cost and effect.
     */
    @Column(nullable = false)
    @Builder.Default
    private Boolean repeatable = false;

    /**
     * Which pool is spent, gained or cleared. Open vocabulary -- deliberately a plain string,
     * not a CHECK-constrained enum, since cards define their own pools.
     */
    @Column(length = 50)
    private String resource;

    /**
     * How much of {@link #resource}, as a static integer. Mutually exclusive with
     * {@link #amountExpression}.
     */
    private Integer amount;

    /**
     * An amount that is not a static integer, which the player works out and enters. Set instead
     * of {@link #amount}, never alongside it.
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
     * A dice count that is neither a literal nor Proficiency, which the player works out and
     * enters. Set instead of {@code damage.diceCount}, never alongside it. Kept as a sibling
     * column rather than widening the shared {@link DamageRoll} embeddable, since
     * {@code Weapon}/{@code Adversary}/{@code Beastform} have no use for it.
     */
    @Column(name = "damage_dice_count_expression", columnDefinition = "TEXT")
    private String damageDiceCountExpression;

    /**
     * A flat, whole-roll addend that is not a static integer, which the player works out and
     * enters. Set instead of {@code damage.modifier}, never alongside it. See
     * {@link #damageDiceCountExpression} for why this is a sibling column rather than part of
     * the embedded {@link DamageRoll}.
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
     * Cost substitution -- names the cost this step replaces.
     */
    @Column(name = "substitutes_for", columnDefinition = "TEXT")
    private String substitutesFor;

    /**
     * The range band this step operates at. There is no separate area vocabulary -- an area is
     * this band plus an origin described in {@link #text}. {@link Range#OUT_OF_RANGE}, a
     * weapon-table-only concept, is not allowed here.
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
     * How {@link #modifierValue}/{@link #modifierValueSource} combines with the base stat.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_operation", length = 10)
    private ModifierOperation modifierOperation;

    /**
     * The modifier's integer operand. A {@code MODIFY_STAT} step has exactly one of this and
     * {@link #modifierValueSource}.
     */
    @Column(name = "modifier_value")
    private Integer modifierValue;

    /**
     * The stat the modifier's operand is read from when it is not a fixed integer. Set instead
     * of {@link #modifierValue}, never alongside it.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "modifier_value_source", length = 20)
    private ModifierValueSource modifierValueSource;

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
     * Identifies the menu this step is an option of. Every step belonging to one menu carries
     * the same key.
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
     * A pick count that is not static, which the player works out and enters. Set instead of
     * {@link #choicePicks}, never alongside it.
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
     * What the structured fields cannot express about this step; the whole content of a
     * {@code NARRATIVE} step. For admins only -- the player reads the feature's own description.
     */
    @Column(columnDefinition = "TEXT")
    private String text;

    /**
     * The material bill of a {@code CRAFT} step, in order. Empty on every other step type.
     */
    @OneToMany(mappedBy = "step", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("displayOrder")
    @BatchSize(size = 100)
    @Builder.Default
    @ToString.Exclude
    private List<FeatureActionStepMaterial> materials = new ArrayList<>();
}
