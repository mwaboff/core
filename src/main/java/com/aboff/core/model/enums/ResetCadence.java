package com.aboff.core.model.enums;

/**
 * When a limited-use {@code FeatureAction}'s use counter refreshes. Absence means unlimited use.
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
