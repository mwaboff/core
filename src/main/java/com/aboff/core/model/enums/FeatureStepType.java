package com.aboff.core.model.enums;

/**
 * What a {@code FeatureActionStep} does. {@code RequiredStepFields} lists the fields each type
 * needs.
 */
public enum FeatureStepType {

    /** A pool is spent or marked. */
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

    /** Something only its text describes. Never a chip. */
    NARRATIVE,

    /** Something is brought into the scene. */
    SUMMON,

    /** The spotlight passes to another adversary. */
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
