package com.aboff.core.model.enums;

/**
 * Who bears the effect of a {@code FeatureActionStep} ({@code payer}), or who makes its roll
 * ({@code roller}). The two are separate fields because they often differ: a caster rolls damage
 * that a target takes. Only a step the actor performs renders as a clickable chip.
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
