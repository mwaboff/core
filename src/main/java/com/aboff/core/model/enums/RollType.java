package com.aboff.core.model.enums;

/**
 * Which kind of roll a {@code ROLL}-type {@code feature_action_step} calls for.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.roll_type} vocabulary.
 * </p>
 */
public enum RollType {

    /** A Spellcast Roll. The trait is fixed by the character's subclass, never per-card. */
    SPELLCAST,

    /** An attack roll with the actor's equipped weapon. */
    ATTACK,

    /** A roll with a named trait -- see {@code FeatureActionStep.trait}. */
    TRAIT,

    /** A Reaction Roll, normally against a printed difficulty. */
    REACTION,

    /** A bare die roll with no duality dice. May populate the embedded damage payload. */
    FLAT
}
