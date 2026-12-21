package com.aboff.core.model.enums;

/**
 * Who bears the effect of a {@code feature_action_step} ({@code payer}), or who makes its roll
 * ({@code roller}). The two fields share this one value set but answer different questions --
 * conflating them was the specific defect the Feature Actions contract's Fireball dry run
 * exposed, so they stay two separate columns even though both are typed {@code StepActor}.
 * <p>
 * Only {@code SELF} may render as a clickable chip; every other value renders as an
 * informational tag. See the Feature Actions encoding contract's {@code closed.payer} and
 * {@code closed.roller} vocabularies.
 * </p>
 */
public enum StepActor {

    /** The entity whose sheet is open -- the acting character. */
    SELF,

    /** The creature targeted by this action. */
    TARGET,

    /** An allied character other than the actor. */
    ALLY,

    /** Everyone inside the action's area of effect. */
    EACH_CREATURE_IN_AREA,

    /** The GM's own pool, or an adversary/environment's own roll. */
    GM
}
