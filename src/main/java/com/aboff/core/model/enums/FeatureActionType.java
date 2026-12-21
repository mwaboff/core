package com.aboff.core.model.enums;

/**
 * Represents what kind of thing a {@code feature_action} row is in the Daggerheart TTRPG system.
 * <p>
 * One row is one clickable chip, or one always-on passive block. See the Feature Actions
 * encoding contract ({@code .research/feature-actions/contract/vocabulary.json}, key
 * {@code closed.action_type}) for the full rationale behind each value.
 * </p>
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
     * The actor turns it on and off; state persists in the uses row's active flag and honours
     * the same reset cadence.
     */
    TOGGLE,

    /**
     * Fires in response to a trigger rather than on the actor's initiative. The verbatim
     * trigger condition is carried in {@code FeatureAction.trigger}.
     */
    REACTION,

    /**
     * A permanent character-build pick, after which the card is vaulted forever. Usually
     * pairs with {@code resetCadence = PERMANENT} and {@code vaultOnUse = true}.
     */
    ONE_TIME_CHOICE
}
