package com.aboff.core.model.enums;

import lombok.Getter;

/**
 * Enum representing the types of advancements available during character level-up
 * in the Daggerheart TTRPG system.
 * <p>
 * Each type belongs to the option block of its minimum tier and of every later tier. A level-up
 * fills exactly two slots, and each type costs one or both of them.
 * </p>
 */
@Getter
public enum AdvancementType {

    /**
     * Boost two trait modifiers by +1 each and mark them.
     */
    BOOST_TRAITS(2, 1, 3, "Gain +1 to two unmarked traits and mark them"),

    /**
     * Gain +1 to maximum hit points.
     */
    GAIN_HP(2, 1, 2, "Gain one Hit Point slot"),

    /**
     * Gain +1 to maximum stress.
     */
    GAIN_STRESS(2, 1, 2, "Gain one Stress slot"),

    /**
     * Boost two experience modifiers by +1 each.
     */
    BOOST_EXPERIENCES(2, 1, 1, "Gain +1 to two different Experiences"),

    /**
     * Gain a new domain card from an accessible domain.
     */
    GAIN_DOMAIN_CARD(2, 1, 1, "Take an extra domain card"),

    /**
     * Gain +1 to evasion.
     */
    BOOST_EVASION(2, 1, 1, "Gain +1 to Evasion"),

    /**
     * Upgrade to the next subclass card within an existing subclass path.
     * Each upgrade uses up one tier's multiclass option.
     */
    UPGRADE_SUBCLASS(3, 1, 1, "Take the next card of your subclass"),

    /**
     * Gain +1 to proficiency. Fills both slots of the level-up.
     */
    BOOST_PROFICIENCY(3, 2, 1, "Gain +1 to Proficiency"),

    /**
     * Add a foundation subclass card and one domain from a new class. Fills both slots of the
     * level-up, can be taken once per character, and uses up one {@link #UPGRADE_SUBCLASS} option.
     */
    MULTICLASS(3, 2, 1, "Add a second class and one of its domains"),

    /**
     * Domain card granted by a subclass feature's {@code BONUS_DOMAIN_CARD_SELECTIONS} modifier.
     * <p>
     * This advancement type is injected by the client when a qualifying subclass feature is taken.
     * It fills no slot, does not count toward {@link #GAIN_DOMAIN_CARD}'s limit, and is not
     * returned by {@code getLevelUpOptions} as a selectable option. The player may equip the
     * card like any other new domain card.
     * </p>
     */
    FEATURE_DOMAIN_CARD(1, 0, Integer.MAX_VALUE, "Take a bonus domain card from a subclass feature"),

    /**
     * Step the Brawler's Combo Die up one size (e.g. d4 to d6). Once per tier, with no carry-over.
     */
    UPGRADE_COMBO_DIE(1, 1, 1, "Increase your Combo Die by one size");

    /**
     * The minimum tier at which this advancement type becomes available.
     */
    private final int minTier;

    /**
     * How many of the level-up's two slots this advancement fills.
     */
    private final int cost;

    /**
     * How many times each tier's option block offers this advancement.
     */
    private final int limitPerTier;

    /**
     * Short player-facing description.
     */
    private final String description;

    AdvancementType(int minTier, int cost, int limitPerTier, String description) {
        this.minTier = minTier;
        this.cost = cost;
        this.limitPerTier = limitPerTier;
        this.description = description;
    }
}
