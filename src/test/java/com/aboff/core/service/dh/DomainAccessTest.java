package com.aboff.core.service.dh;

import com.aboff.core.model.entity.dh.Class;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.SubclassCard;
import com.aboff.core.model.entity.dh.SubclassPath;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class DomainAccessTest {

    private final SubclassCard wizard = card(10L, 1L, 1L, 2L);
    private final SubclassCard druid = card(20L, 2L, 2L, 3L, 4L);

    @Test
    void of_singleClass_allowsCardsUpToTheCharacterLevel() {
        assertThat(DomainAccess.of(List.of(wizard), List.of(), 5).maxLevelByDomainId())
                .isEqualTo(Map.of(1L, 5, 2L, 5));
    }

    @Test
    void of_multiclass_addsOnlyTheChosenDomainAtHalfLevelRoundedUp() {
        DomainAccess access = DomainAccess.of(
                List.of(wizard, druid), List.of(new DomainAccess.Multiclass(2L, 3L)), 5);

        assertThat(access.maxLevelByDomainId()).isEqualTo(Map.of(1L, 5, 2L, 5, 3L, 3));
        assertThat(access.includes(4L)).isFalse();
    }

    @Test
    void of_multiclassWithoutARecordedDomain_addsEveryNewDomainAtHalfLevel() {
        assertThat(DomainAccess.of(List.of(wizard, druid), List.of(new DomainAccess.Multiclass(2L, null)), 6)
                .maxLevelByDomainId()).isEqualTo(Map.of(1L, 6, 2L, 6, 3L, 3, 4L, 3));
    }

    @Test
    void of_secondClassWithNoMulticlassEntry_countsAsOriginal() {
        assertThat(DomainAccess.of(List.of(wizard, druid), List.of(), 6).maxLevelByDomainId())
                .isEqualTo(Map.of(1L, 6, 2L, 6, 3L, 6, 4L, 6));
    }

    @Test
    void of_multiclassWhoseClassIsNoLongerHeld_isIgnored() {
        assertThat(DomainAccess.of(List.of(wizard), List.of(new DomainAccess.Multiclass(2L, 3L)), 6)
                .maxLevelByDomainId()).isEqualTo(Map.of(1L, 6, 2L, 6));
    }

    private static SubclassCard card(Long id, Long classId, Long... domainIds) {
        return SubclassCard.builder().id(id).subclassPath(SubclassPath.builder().id(id)
                .associatedClass(Class.builder().id(classId).build())
                .associatedDomains(Arrays.stream(domainIds)
                        .map(domainId -> Domain.builder().id(domainId).build())
                        .collect(Collectors.toSet()))
                .build()).build();
    }
}
