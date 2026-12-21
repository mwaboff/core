package com.aboff.core.model.enums;

/**
 * When a limited-use {@code feature_action}'s use counter refreshes.
 * <p>
 * Mirrors the Feature Actions encoding contract's {@code closed.reset_cadence} vocabulary.
 * There is deliberately no {@code ENCOUNTER} value -- zero occurrences in either rulebook --
 * and {@code GM_TURN} exists despite being adversary/environment-only content, deferred rather
 * than removed. Absence (a null {@code FeatureAction.resetCadence}) means unlimited use.
 * </p>
 */
public enum ResetCadence {

    /**
     * Refreshes on either rest type. RAW "once per rest".
     */
    ANY_REST,

    /**
     * Refreshes only on a long rest. RAW "once per long rest".
     */
    LONG_REST,

    /**
     * Refreshes only on a short rest. RAW "once per short rest".
     */
    SHORT_REST,

    /**
     * Refreshes once per session. Cleared manually by the new-session control.
     */
    SESSION,

    /**
     * Refreshes once per scene. Nothing models a scene boundary, so it is also cleared by the
     * new-session control.
     */
    SCENE,

    /**
     * Refreshes per GM turn. Adversary/environment content only -- meaningless on a player
     * sheet.
     */
    GM_TURN,

    /**
     * Never refreshes: one-time and irreversible. Undoing one is a manual pip click.
     */
    PERMANENT
}
