package com.aboff.core.model.enums;

/**
 * How a {@code feature_action_step}'s embedded modifier condition compares its
 * {@link ConditionStat} against its integer value.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.comparator} vocabulary. Ships
 * all six arithmetic relations even though only {@code EQ} and {@code LTE} are attested in the
 * corpus today -- unlike the contract's other closed vocabularies, this one is a total relation
 * set derived from arithmetic rather than a corpus-derived taxonomy, so it cannot need a seventh
 * value.
 * </p>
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
