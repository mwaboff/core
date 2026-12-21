package com.aboff.core.model.enums;

/**
 * How the dice of one pool held by a {@code feature_action_step} combine into a single value.
 * Only needed when the rules call for something other than the ordinary sum.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.aggregation} vocabulary. Legal
 * on any step that holds a dice pool -- a populated damage payload, or a resource step whose
 * amount is a rolled expression -- and goes on the step that holds the pool, never on a
 * downstream step that consumes the result.
 * </p>
 */
public enum Aggregation {

    /** Add the dice together. The ordinary case; a null value means exactly this. */
    SUM,

    /** Take the single highest die. */
    MAX
}
