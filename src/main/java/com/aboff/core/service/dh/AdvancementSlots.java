package com.aboff.core.service.dh;

import com.aboff.core.model.enums.AdvancementType;

import java.util.ArrayList;
import java.util.List;

/**
 * Works out which advancement options a character still has open for the next level-up.
 * <p>
 * Each tier from 2 upwards adds a block of options, and options left unused in an earlier block
 * stay available. Pure and stateless apart from its inputs.
 * </p>
 */
final class AdvancementSlots {

    /** The number of slots every level-up must fill. */
    static final int SLOTS_PER_LEVEL_UP = 2;

    private static final int MAX_LEVEL = 10;

    private final AdvancementHistory history;
    private final int tier;
    private final boolean multiclassed;

    /**
     * @param history everything the character has taken so far
     * @param tier the tier of the level being reached
     * @param multiclassed whether the character has a class gained by multiclassing
     */
    AdvancementSlots(AdvancementHistory history, int tier, boolean multiclassed) {
        this.history = history;
        this.tier = tier;
        this.multiclassed = multiclassed;
    }

    /**
     * Counts how many more times an option can be picked.
     *
     * @param type the advancement type
     * @return the remaining picks, never negative
     */
    int remaining(AdvancementType type) {
        if (type == AdvancementType.FEATURE_DOMAIN_CARD) {
            return Integer.MAX_VALUE;
        }
        int remaining = switch (type) {
            // Once per tier: an unused upgrade does not carry over.
            case UPGRADE_COMBO_DIE -> type.getLimitPerTier() - usedInTier(type);
            // Multiclassing crosses out one unused subclass upgrade.
            case UPGRADE_SUBCLASS -> unusedPicks(type) - (multiclassed ? 1 : 0);
            // Once per character, and each subclass upgrade crosses out its own tier's multiclass option.
            case MULTICLASS -> multiclassed || unusedPicks(AdvancementType.UPGRADE_SUBCLASS) <= 0 ? 0 : 1;
            default -> unusedPicks(type);
        };
        return Math.max(0, remaining);
    }

    /** Counts how often an option was already taken during the tier being levelled in. */
    int usedInTier(AdvancementType type) {
        return history.timesUsedInTier(type, tier);
    }

    /**
     * Explains to the player why an option cannot be picked.
     *
     * @param type the advancement type
     * @return the reason, or null while the option is still available
     */
    String unavailableReason(AdvancementType type) {
        if (remaining(type) > 0) {
            return null;
        }
        return switch (type) {
            case MULTICLASS -> multiclassed
                    ? "You have already multiclassed"
                    : "Upgrading your subclass used this option";
            case UPGRADE_SUBCLASS -> unusedPicks(type) > 0
                    ? "Multiclassing used this option"
                    : "All slots for this option are used";
            case UPGRADE_COMBO_DIE -> "You have already used this option in this tier";
            default -> "All slots for this option are used";
        };
    }

    /**
     * Lists the card level caps of the extra-domain-card slots that are still open.
     * <p>
     * Each past pick, oldest first, fills the lowest open slot that allows its card, which leaves
     * the player the most permissive slots.
     * </p>
     *
     * @param pastCardLevels levels of the cards gained through this option so far, oldest first
     * @param nextLevel the level being reached, which caps every slot
     * @return one cap per open slot, highest first; empty if every slot is used
     */
    List<Integer> openExtraCardCaps(List<Integer> pastCardLevels, int nextLevel) {
        List<Integer> openCaps = new ArrayList<>();
        for (int block = AdvancementType.GAIN_DOMAIN_CARD.getMinTier(); block <= tier; block++) {
            openCaps.add(extraCardCapOfBlock(block));
        }
        for (int cardLevel : pastCardLevels) {
            if (openCaps.isEmpty()) {
                break;
            }
            Integer used = openCaps.stream().filter(cap -> cap >= cardLevel).findFirst().orElse(openCaps.getLast());
            openCaps.remove(used);
        }
        return openCaps.reversed().stream().map(cap -> Math.min(cap, nextLevel)).toList();
    }

    private int unusedPicks(AdvancementType type) {
        int unlockedBlocks = Math.max(0, tier - type.getMinTier() + 1);
        return type.getLimitPerTier() * unlockedBlocks - history.timesUsed(type);
    }

    private static int extraCardCapOfBlock(int block) {
        return switch (block) {
            case 2 -> 4;
            case 3 -> 7;
            default -> MAX_LEVEL;
        };
    }
}
