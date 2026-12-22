package com.aboff.core.model.enums;

/**
 * How a {@code FeatureActionStep}'s modifier condition compares its {@link ConditionStat} against
 * its integer value.
 */
public enum ConditionComparator {

    /** Equal to. */
    EQ,

    /** Not equal to. */
    NEQ,

    /** Strictly less than. */
    LT,

    /** Less than or equal to. */
    LTE,

    /** Strictly greater than. */
    GT,

    /** Greater than or equal to. */
    GTE
}
