package com.aboff.core.model.enums;

/**
 * When a limited-use {@code FeatureAction}'s use counter refreshes ({@code resetCadence}). Absence
 * means unlimited use. {@code endsOn} uses the same values, for what ends an action's effect, but
 * allows only {@link #ANY_REST}, {@link #LONG_REST} and {@link #SESSION}.
 */
public enum ResetCadence {

    /**
     * Refreshes on either rest type.
     */
    ANY_REST,

    /**
     * Refreshes only on a long rest.
     */
    LONG_REST,

    /**
     * Refreshes only on a short rest.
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
