package com.aboff.core.model.enums;

/**
 * How much of a {@code FeatureActionStep}'s rolled damage lands. Absent means {@link #FULL}. A
 * target halving or negating damage is that target's math, not a step on the actor's sheet.
 */
public enum DamageScale {

    /** All of the rolled damage. */
    FULL,

    /** Half the rolled damage. */
    HALF
}
