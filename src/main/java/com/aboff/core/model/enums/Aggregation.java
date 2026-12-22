package com.aboff.core.model.enums;

/**
 * How the dice of a {@code FeatureActionStep} combine into a single value. Goes on the step that
 * holds the dice, not on one that uses the result.
 */
public enum Aggregation {

    /** Add the dice together. The ordinary case; a null value means exactly this. */
    SUM,

    /** Take the single highest die. */
    MAX
}
