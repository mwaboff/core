package com.aboff.core.model.enums;

/**
 * What kind of thing a {@code FeatureAction} is.
 */
public enum FeatureActionType {

    /**
     * The actor chooses to use it, in play. Renders as a clickable chip when the actor
     * context allows.
     */
    ACTIVE,

    /**
     * Always on while the card is equipped, held or in loadout. Feeds the modifier engine;
     * renders no button.
     */
    PASSIVE,

    /**
     * The actor turns it on and off.
     */
    TOGGLE,

    /**
     * Something else sets it off, described in {@code FeatureAction.trigger}.
     */
    REACTION,

    /**
     * A permanent character-build pick, after which the card is vaulted forever. Usually
     * pairs with {@code resetCadence = PERMANENT} and {@code vaultOnUse = true}.
     */
    ONE_TIME_CHOICE
}
