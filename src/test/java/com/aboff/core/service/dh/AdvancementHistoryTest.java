package com.aboff.core.service.dh;

import com.aboff.core.model.entity.dh.CharacterAdvancementLog;
import com.aboff.core.model.enums.AdvancementType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdvancementHistoryTest {

    @Test
    void from_readsPicksInOrderWithTheirDetails() {
        AdvancementHistory history = read(
                log(2, "{\"advancements\":[{\"type\":\"GAIN_DOMAIN_CARD\",\"domainCardId\":7},{\"type\":\"GAIN_HP\"}]}"),
                log(5, "{\"advancements\":[{\"type\":\"MULTICLASS\",\"subclassCardId\":40,\"multiclassDomainId\":2}]}"));

        assertThat(history.ofType(AdvancementType.GAIN_DOMAIN_CARD))
                .containsExactly(new AdvancementHistory.Pick(1L, 2, AdvancementType.GAIN_DOMAIN_CARD, null, null, 7L));
        assertThat(history.ofType(AdvancementType.MULTICLASS))
                .containsExactly(new AdvancementHistory.Pick(1L, 3, AdvancementType.MULTICLASS, 40L, 2L, null));
        assertThat(history.timesUsed(AdvancementType.GAIN_HP)).isEqualTo(1);
        assertThat(history.timesUsedInTier(AdvancementType.GAIN_HP, 3)).isZero();
    }

    @Test
    void from_skipsUnreadableLogsAndLogsWithoutAdvancements() {
        AdvancementHistory history = read(
                log(2, "not json"),
                log(3, "{}"),
                log(4, "{\"advancements\":[{\"type\":\"NO_LONGER_EXISTS\"}]}"),
                log(5, "{\"advancements\":[{\"type\":\"GAIN_HP\"}]}"));

        assertThat(history.timesUsed(AdvancementType.GAIN_HP)).isEqualTo(1);
    }

    @Test
    void from_ignoresLevelsAboveTheCurrentOneAndReplacedLevelUps() {
        AdvancementHistory history = AdvancementHistory.from(List.of(
                log(2, "{\"advancements\":[{\"type\":\"GAIN_HP\"}]}"),
                log(3, "{\"advancements\":[{\"type\":\"BOOST_EVASION\"}]}"),
                log(3, "{\"advancements\":[{\"type\":\"GAIN_STRESS\"}]}"),
                log(4, "{\"advancements\":[{\"type\":\"BOOST_TRAITS\"}]}")), 3, new ObjectMapper());

        assertThat(history.timesUsed(AdvancementType.GAIN_HP)).isEqualTo(1);
        assertThat(history.timesUsed(AdvancementType.BOOST_EVASION)).isZero();
        assertThat(history.timesUsed(AdvancementType.GAIN_STRESS)).isEqualTo(1);
        assertThat(history.timesUsed(AdvancementType.BOOST_TRAITS)).isZero();
    }

    private AdvancementHistory read(CharacterAdvancementLog... logs) {
        return AdvancementHistory.from(List.of(logs), 10, new ObjectMapper());
    }

    private CharacterAdvancementLog log(int toLevel, String json) {
        return CharacterAdvancementLog.builder().id(1L).toLevel(toLevel).tier(toLevel < 5 ? 2 : 3).advancementData(json).build();
    }
}
