package com.aboff.core.model.enums;

/**
 * Which roll outcome spends a use of a limited-use {@code FeatureAction}. Absence means the use is
 * always spent. Bookkeeping only: a chip is never disabled or hidden by this.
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
