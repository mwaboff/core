package com.aboff.core.service.dh;

import com.aboff.core.model.enums.AdvancementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancementSlotsTest {

    @ParameterizedTest
    @CsvSource({
            "BOOST_TRAITS, 3, 6, 9",
            "GAIN_HP, 2, 4, 6",
            "GAIN_STRESS, 2, 4, 6",
            "BOOST_EXPERIENCES, 1, 2, 3",
            "GAIN_DOMAIN_CARD, 1, 2, 3",
            "BOOST_EVASION, 1, 2, 3",
            "UPGRADE_SUBCLASS, 0, 1, 2",
            "BOOST_PROFICIENCY, 0, 1, 2",
            "MULTICLASS, 0, 1, 1",
            "UPGRADE_COMBO_DIE, 1, 1, 1"
    })
    void remaining_withNothingUsed_addsUpTheUnlockedTiers(AdvancementType type, int tier2, int tier3, int tier4) {
        assertThat(slots(2).remaining(type)).isEqualTo(tier2);
        assertThat(slots(3).remaining(type)).isEqualTo(tier3);
        assertThat(slots(4).remaining(type)).isEqualTo(tier4);
    }

    @ParameterizedTest
    @CsvSource({
            // tier, upgrades used, multiclassed, upgrades remaining, multiclass remaining
            "3, 1, false, 0, 0",
            "3, 0, true, 0, 0",
            "4, 1, false, 1, 1",
            "4, 2, false, 0, 0",
            "4, 0, true, 1, 0",
            "4, 1, true, 0, 0"
    })
    void remaining_subclassUpgradesAndMulticlassingUseEachOthersOptions(
            int tier, int upgradesUsed, boolean multiclassed, int upgradesRemaining, int multiclassRemaining) {
        List<AdvancementType> used = new ArrayList<>();
        for (int i = 0; i < upgradesUsed; i++) {
            used.add(AdvancementType.UPGRADE_SUBCLASS);
        }
        if (multiclassed) {
            used.add(AdvancementType.MULTICLASS);
        }

        AdvancementSlots slots = slots(tier, used.toArray(AdvancementType[]::new));

        assertThat(slots.remaining(AdvancementType.UPGRADE_SUBCLASS)).isEqualTo(upgradesRemaining);
        assertThat(slots.remaining(AdvancementType.MULTICLASS)).isEqualTo(multiclassRemaining);
    }

    @Test
    void remaining_neverGoesNegativeForOldCharactersOverTheLimit() {
        AdvancementSlots slots = slots(3, AdvancementType.BOOST_PROFICIENCY, AdvancementType.BOOST_PROFICIENCY,
                AdvancementType.MULTICLASS, AdvancementType.MULTICLASS);

        assertThat(slots.remaining(AdvancementType.BOOST_PROFICIENCY)).isZero();
        assertThat(slots.remaining(AdvancementType.MULTICLASS)).isZero();
        assertThat(slots.remaining(AdvancementType.UPGRADE_SUBCLASS)).isZero();
    }

    @Test
    void remaining_comboDieIsCountedPerTier() {
        // The helper records every pick in tier 3.
        assertThat(slots(3, AdvancementType.UPGRADE_COMBO_DIE).remaining(AdvancementType.UPGRADE_COMBO_DIE)).isZero();
        assertThat(slots(4, AdvancementType.UPGRADE_COMBO_DIE).remaining(AdvancementType.UPGRADE_COMBO_DIE)).isEqualTo(1);
    }

    @Test
    void unavailableReason_explainsWhyAnOptionIsClosed() {
        assertThat(slots(3).unavailableReason(AdvancementType.MULTICLASS)).isNull();
        assertThat(slots(3, AdvancementType.MULTICLASS).unavailableReason(AdvancementType.MULTICLASS))
                .isEqualTo("You have already multiclassed");
        assertThat(slots(3, AdvancementType.MULTICLASS).unavailableReason(AdvancementType.UPGRADE_SUBCLASS))
                .isEqualTo("Multiclassing used this option");
        assertThat(slots(3, AdvancementType.UPGRADE_SUBCLASS).unavailableReason(AdvancementType.MULTICLASS))
                .isEqualTo("Upgrading your subclass used this option");
        assertThat(slots(3, AdvancementType.UPGRADE_SUBCLASS).unavailableReason(AdvancementType.UPGRADE_SUBCLASS))
                .isEqualTo("All slots for this option are used");
    }

    @Test
    void openExtraCardCaps_limitsEachSlotByItsTierAndTheNewLevel() {
        assertThat(slots(2).openExtraCardCaps(List.of(), 3)).containsExactly(3);
        assertThat(slots(3).openExtraCardCaps(List.of(), 6)).containsExactly(6, 4);
        assertThat(slots(4).openExtraCardCaps(List.of(), 9)).containsExactly(9, 7, 4);
    }

    @Test
    void openExtraCardCaps_pastPicksUseTheLowestSlotThatFits() {
        assertThat(slots(4).openExtraCardCaps(List.of(3), 9)).containsExactly(9, 7);
        assertThat(slots(4).openExtraCardCaps(List.of(8), 9)).containsExactly(7, 4);
        assertThat(slots(4).openExtraCardCaps(List.of(3, 2), 9)).containsExactly(9);
        assertThat(slots(4).openExtraCardCaps(List.of(5, 3, 8), 9)).isEmpty();
    }

    @Test
    void openExtraCardCaps_toleratesMorePastPicksThanSlots() {
        assertThat(slots(2).openExtraCardCaps(List.of(9, 1), 4)).isEmpty();
    }

    private AdvancementSlots slots(int tier, AdvancementType... used) {
        List<AdvancementHistory.Pick> picks = new ArrayList<>();
        for (AdvancementType type : used) {
            picks.add(new AdvancementHistory.Pick(1L, 3, type, null, null, null));
        }
        return new AdvancementSlots(new AdvancementHistory(picks), tier,
                List.of(used).contains(AdvancementType.MULTICLASS));
    }
}
