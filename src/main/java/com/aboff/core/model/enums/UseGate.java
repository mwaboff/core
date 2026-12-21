package com.aboff.core.model.enums;

/**
 * Which roll outcome burns a use of a limited-use {@code feature_action}.
 * <p>
 * Governs only {@code FeatureAction.consumesUseOn}: whether pressing the chip consumes one of
 * {@code usesMax}. This is bookkeeping, not branching -- a chip is never disabled or hidden by
 * its value. Absence means the use is always consumed, which is the ordinary case; there is
 * deliberately no {@code ALWAYS} value, since that meaning is already carried by a null. See the
 * Feature Actions encoding contract's {@code closed.use_gate} vocabulary.
 * </p>
 */
public enum UseGate {

    /**
     * The use is spent only when the action's roll succeeds; a failed attempt costs nothing.
     */
    SUCCESS,

    /**
     * The use is spent only when the roll fails.
     */
    FAILURE
}
