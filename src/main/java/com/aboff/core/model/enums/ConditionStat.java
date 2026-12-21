package com.aboff.core.model.enums;

/**
 * Which piece of persistent character state a {@code feature_action_step}'s embedded modifier
 * condition gate reads.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.condition_stat} vocabulary. This
 * names persistent state the sheet already holds at every instant, never a moment, an event, a
 * roll outcome, or another character -- that restriction is load-bearing and is what stops the
 * condition from becoming an escape hatch for effects that fire at a moment rather than a
 * standing state.
 * </p>
 */
public enum ConditionStat {

    /** How many of the actor's Stress slots are still unmarked. */
    STRESS_UNMARKED,

    /** How many of the actor's Hit Points are still unmarked. */
    HIT_POINTS_UNMARKED,

    /** The actor's current Hope. */
    HOPE,

    /** How many pieces of armor the actor has equipped. */
    EQUIPPED_ARMOR
}
