package com.aboff.core.model.enums;

/**
 * What one ordered {@code feature_action_step} row does inside its parent {@code feature_action}.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.step_type} vocabulary (14
 * values). Which of {@link com.aboff.core.model.entity.dh.FeatureActionStep}'s other fields are
 * meaningful depends on this value -- see the field javadocs there.
 * </p>
 */
public enum FeatureStepType {

    /** A pool is spent or marked -- e.g. mark a Stress. */
    SPEND_RESOURCE,

    /** A pool is gained. */
    GAIN_RESOURCE,

    /** Marked boxes are cleared -- distinct from a gain, which adds instead of un-marking. */
    CLEAR_RESOURCE,

    /** A die roll is made. */
    ROLL,

    /** Damage is rolled. */
    DAMAGE,

    /** A condition is applied. */
    APPLY_CONDITION,

    /** A stat changes -- carries the embedded modifier. */
    MODIFY_STAT,

    /** Un-encodable prose that still belongs to this action. Never a chip. */
    NARRATIVE,

    /** Adversary Summoning -- a creature is brought into the scene. GM screen only. */
    SUMMON,

    /** Adversary Spotlighting -- the spotlight passes to another adversary. GM screen only. */
    GRANT_SPOTLIGHT,

    /** A build-time configuration pick, distinct from an in-play toggle. */
    PLAYER_CHOICE,

    /** A multi-resource material bill. Uses the repeating materials collection. */
    CRAFT,

    /** An effect that would otherwise happen does not. */
    NEGATE_EFFECT,

    /** A roll result is re-read as a different result. */
    RECLASSIFY_OUTCOME
}
