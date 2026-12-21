package com.aboff.core.model.enums;

/**
 * How much of a {@code feature_action_step}'s rolled damage lands. Absent means {@link #FULL}.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.damage_scale} vocabulary. Has
 * zero corpus instances by design (D41): a damage chip always rolls the full printed damage, and
 * a target's own halving or negation is that target's math, not a step on the actor's sheet.
 * </p>
 */
public enum DamageScale {

    /** All of the rolled damage. */
    FULL,

    /** Half the rolled damage. */
    HALF
}
