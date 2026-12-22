package com.aboff.core.model.enums;

/**
 * Which piece of character state a {@code FeatureActionStep}'s modifier condition reads. Always
 * something the sheet holds at every instant, never an event or a roll's outcome.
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
