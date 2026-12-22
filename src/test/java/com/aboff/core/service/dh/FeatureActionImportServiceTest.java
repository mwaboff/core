package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.FeatureActionShardImportRequest;
import com.aboff.core.model.dto.dh.request.ShardAction;
import com.aboff.core.model.dto.dh.request.ShardActionStep;
import com.aboff.core.model.dto.dh.request.ShardCard;
import com.aboff.core.model.dto.dh.request.ShardFeature;
import com.aboff.core.model.dto.dh.request.ShardSynergyGate;
import com.aboff.core.model.dto.dh.response.FeatureActionImportFailure;
import com.aboff.core.model.dto.dh.response.FeatureActionImportResponse;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureActionStepMaterialRepository;
import com.aboff.core.repository.dh.FeatureActionStepRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FeatureActionImportService}: name/description normalization and the
 * strict, fail-loud matching mechanism (D25) -- ambiguous or missing matches must fail the card
 * without writing anything, matches must write, and a dry run must never touch the repositories.
 */
@ExtendWith(MockitoExtension.class)
class FeatureActionImportServiceTest {

    @Mock
    private DomainCardRepository domainCardRepository;
    @Mock
    private DomainRepository domainRepository;
    @Mock
    private FeatureActionRepository featureActionRepository;
    @Mock
    private FeatureActionStepRepository featureActionStepRepository;
    @Mock
    private FeatureActionStepMaterialRepository featureActionStepMaterialRepository;

    @InjectMocks
    private FeatureActionImportService service;

    private DomainCard card;
    private Feature feature;

    @BeforeEach
    void setUp() {
        card = DomainCard.builder()
                .id(1L)
                .name("Book Of Ava")
                .isOfficial(true)
                .build();

        feature = Feature.builder()
                .id(10L)
                .featureType(FeatureType.DOMAIN)
                .description("You gain a bonus. This ends the spell.")
                .build();

        card.setFeatures(Set.of(feature));
    }

    // ==================== normalizeName ====================

    @Test
    void normalizeName_isCaseInsensitive() {
        assertThat(FeatureActionImportService.normalizeName("Book Of Ava"))
                .isEqualTo(FeatureActionImportService.normalizeName("book of ava"));
    }

    @Test
    void normalizeName_normalizesCurlyApostrophes() {
        assertThat(FeatureActionImportService.normalizeName("A Soldier’s Bond"))
                .isEqualTo(FeatureActionImportService.normalizeName("A Soldier'S Bond"));
    }

    @Test
    void normalizeName_handlesNull() {
        assertThat(FeatureActionImportService.normalizeName(null)).isEmpty();
    }

    // ==================== normalizeDescription ====================

    @Test
    void normalizeDescription_collapsesWhitespaceAndUnescapesLiteralNewline() {
        String shardStyle = "Line one.\n\nLine two.";
        String dbStyle = "Line one.\\nLine two.";
        // Both reduce to the same whitespace-collapsed string once the literal "\n" is unescaped.
        assertThat(FeatureActionImportService.normalizeDescription(shardStyle))
                .isEqualTo(FeatureActionImportService.normalizeDescription(dbStyle));
    }

    @Test
    void normalizeDescription_normalizesCurlyQuotesDashesAndBullets() {
        String curly = "‘Hi’ — the • point";
        String straight = "'Hi' - the - point";
        assertThat(FeatureActionImportService.normalizeDescription(curly)).isEqualTo(straight);
    }

    @Test
    void normalizeDescription_isCaseSensitive() {
        assertThat(FeatureActionImportService.normalizeDescription("Tava's Armor"))
                .isNotEqualTo(FeatureActionImportService.normalizeDescription("tava's armor"));
    }

    @Test
    void normalizeDescription_handlesNull() {
        assertThat(FeatureActionImportService.normalizeDescription(null)).isEmpty();
    }

    // ==================== importShard: matching ====================

    @Test
    void importShard_dryRun_matchesUnambiguousCardAndFeature_andWritesNothing() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.isDryRun()).isTrue();
        assertThat(response.getCardsMatched()).isEqualTo(1);
        assertThat(response.getCardsFailed()).isEqualTo(0);
        assertThat(response.getFeaturesWritten()).isEqualTo(1);
        assertThat(response.getActionsWritten()).isEqualTo(1);
        assertThat(response.getMatchedCardNames()).containsExactly("Book of Ava");
        assertThat(response.getFailures()).isEmpty();

        verify(featureActionRepository, never()).deleteAll(any());
        verify(featureActionRepository, never()).save(any());
    }

    @Test
    void importShard_write_deletesExistingActionsAndInsertsShardActions() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        FeatureAction stale = FeatureAction.builder().id(99L).feature(feature).displayOrder(0)
                .actionType(FeatureActionType.PASSIVE).build();
        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(feature.getId()))
                .thenReturn(List.of(stale));
        when(featureActionRepository.save(any(FeatureAction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());

        FeatureActionImportResponse response = service.importShard(shard, false);

        assertThat(response.isDryRun()).isFalse();
        assertThat(response.getCardsMatched()).isEqualTo(1);
        assertThat(response.getFeaturesWritten()).isEqualTo(1);

        verify(featureActionRepository).deleteAll(List.of(stale));
        verify(featureActionRepository).save(any(FeatureAction.class));
    }

    @Test
    void importShard_cardNameNotFound_failsThatCardOnly() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        FeatureActionShardImportRequest shard = shardWith("No Such Card", "some description");

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsMatched()).isEqualTo(0);
        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures()).hasSize(1);
        assertThat(response.getFailures().get(0).getCardName()).isEqualTo("No Such Card");
        assertThat(response.getFailures().get(0).getReason()).contains("no active domain card");
    }

    @Test
    void importShard_ambiguousCardName_failsAndReportsCount() {
        DomainCard duplicate = DomainCard.builder().id(2L).name("Book Of Ava").isOfficial(true).build();
        duplicate.setFeatures(Set.of());
        when(domainCardRepository.findAll()).thenReturn(List.of(card, duplicate));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures().get(0).getReason()).contains("ambiguous").contains("2");
    }

    @Test
    void importShard_featureDescriptionDoesNotAlign_failsWholeCard() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", "A completely different description.");

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsMatched()).isEqualTo(0);
        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures().get(0).getReason()).contains("does not align");
        verify(featureActionRepository, never()).save(any());
    }

    @Test
    void importShard_featureDescriptionAmbiguous_failsWholeCard() {
        Feature duplicateFeature = Feature.builder().id(11L).featureType(FeatureType.DOMAIN)
                .description(feature.getDescription()).build();
        card.setFeatures(Set.of(feature, duplicateFeature));
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures().get(0).getReason()).contains("aligns ambiguously");
    }

    @Test
    void importShard_unsupportedCardType_failsWithReason() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        ShardCard shardCard = ShardCard.builder()
                .name("Some Weapon")
                .cardType("WEAPON")
                .features(List.of())
                .build();
        FeatureActionShardImportRequest shard = FeatureActionShardImportRequest.builder()
                .batchId("WPN-01")
                .cards(List.of(shardCard))
                .build();

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures().get(0).getReason()).contains("not supported");
    }

    @Test
    void importShard_apostropheAndCaseNormalizedNameStillMatches() {
        DomainCard soldiersBond = DomainCard.builder().id(3L).name("A Soldier’S Bond").isOfficial(true).build();
        Feature f = Feature.builder().id(20L).featureType(FeatureType.DOMAIN).description("Some text.").build();
        soldiersBond.setFeatures(Set.of(f));
        when(domainCardRepository.findAll()).thenReturn(List.of(soldiersBond));

        FeatureActionShardImportRequest shard = shardWith("A Soldier's Bond", "Some text.");

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getCardsMatched()).isEqualTo(1);
        assertThat(response.getFailures()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void importShard_unknownSynergyGateDomain_failsThatCardOnly(boolean dryRun) {
        Feature gatedFeature = Feature.builder().id(30L).featureType(FeatureType.DOMAIN)
                .description("Gated text.").build();
        DomainCard gatedCard = DomainCard.builder().id(4L).name("Gated Card").isOfficial(true).build();
        gatedCard.setFeatures(Set.of(gatedFeature));
        when(domainCardRepository.findAll()).thenReturn(List.of(card, gatedCard));
        when(domainRepository.findAll()).thenReturn(List.of(Domain.builder().id(5L).name("Arcana").build()));
        lenient().when(featureActionRepository.save(any(FeatureAction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ShardCard gatedShardCard = shardWith("Gated Card", "Gated text.").getCards().get(0);
        gatedShardCard.getFeatures().get(0).getActions().get(0).setSynergyGate(
                ShardSynergyGate.builder().domain("NO_SUCH_DOMAIN").minCount(4).build());
        ShardCard goodShardCard = shardWith("Book of Ava", feature.getDescription()).getCards().get(0);
        FeatureActionShardImportRequest shard = FeatureActionShardImportRequest.builder()
                .batchId("DOM-01")
                .cards(List.of(gatedShardCard, goodShardCard))
                .build();

        FeatureActionImportResponse response = service.importShard(shard, dryRun);

        assertThat(response.getMatchedCardNames()).containsExactly("Book of Ava");
        assertThat(response.getActionsWritten()).isEqualTo(1);
        assertThat(response.getFailures()).singleElement().satisfies(failure -> {
            assertThat(failure.getCardName()).isEqualTo("Gated Card");
            assertThat(failure.getReason()).contains("synergy_gate.domain", "NO_SUCH_DOMAIN");
        });
        verify(featureActionRepository, never())
                .findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(gatedFeature.getId());
    }

    @Test
    void importShard_write_resolvesSynergyGateDomainCaseInsensitively() {
        Domain arcana = Domain.builder().id(5L).name("Arcana").build();
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        when(domainRepository.findAll()).thenReturn(List.of(arcana));
        when(featureActionRepository.save(any(FeatureAction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());
        shard.getCards().get(0).getFeatures().get(0).getActions().get(0).setSynergyGate(
                ShardSynergyGate.builder().domain("ARCANA").minCount(4).build());

        service.importShard(shard, false);

        ArgumentCaptor<FeatureAction> saved = ArgumentCaptor.forClass(FeatureAction.class);
        verify(featureActionRepository).save(saved.capture());
        assertThat(saved.getValue().getSynergyGateDomain()).isSameAs(arcana);
        assertThat(saved.getValue().getSynergyGateMinCount()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void importShard_twoShardFeaturesAlignToSameFeature_failsWholeCard(boolean dryRun) {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        ShardFeature first = shardWith("Book of Ava", feature.getDescription()).getCards().get(0).getFeatures().get(0);
        // Differs only in whitespace, so it collides after normalization.
        ShardFeature second = shardWith("Book of Ava", "You gain a bonus.\n\nThis ends the spell.")
                .getCards().get(0).getFeatures().get(0);
        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());
        shard.getCards().get(0).setFeatures(List.of(first, second));

        FeatureActionImportResponse response = service.importShard(shard, dryRun);

        assertThat(response.getCardsMatched()).isZero();
        assertThat(response.getFeaturesWritten()).isZero();
        assertThat(response.getFailures()).singleElement().satisfies(failure -> {
            assertThat(failure.getCardName()).isEqualTo("Book of Ava");
            assertThat(failure.getReason()).contains("more than one shard feature");
        });
        verify(featureActionRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void importShard_sameCardListedTwice_failsEveryCopyButNotOtherCards(boolean dryRun) {
        Feature otherFeature = Feature.builder()
                .id(20L)
                .featureType(FeatureType.DOMAIN)
                .description("Another feature.")
                .build();
        DomainCard otherCard = DomainCard.builder().id(2L).name("A Soldier'S Bond").isOfficial(true).build();
        otherCard.setFeatures(Set.of(otherFeature));
        when(domainCardRepository.findAll()).thenReturn(List.of(card, otherCard));
        lenient().when(featureActionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(featureActionStepRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());
        ShardCard first = shard.getCards().get(0);
        ShardCard other = shardWith("A Soldier’s Bond", "Another feature.").getCards().get(0);
        // Differs only in case, so it is the same card after normalization.
        ShardCard second = shardWith("BOOK OF AVA", feature.getDescription()).getCards().get(0);
        shard.setCards(List.of(first, other, second));

        FeatureActionImportResponse response = service.importShard(shard, dryRun);

        assertThat(response.getMatchedCardNames()).containsExactly("A Soldier’s Bond");
        assertThat(response.getFeaturesWritten()).isEqualTo(1);
        assertThat(response.getFailures()).hasSize(2)
                .allSatisfy(failure -> assertThat(failure.getReason()).contains("listed 2 times"));
        assertThat(response.getFailures()).extracting(FeatureActionImportFailure::getCardName)
                .containsExactly("Book of Ava", "BOOK OF AVA");
        ArgumentCaptor<FeatureAction> saved = ArgumentCaptor.forClass(FeatureAction.class);
        verify(featureActionRepository, times(dryRun ? 0 : 1)).save(saved.capture());
        assertThat(saved.getAllValues()).allSatisfy(action -> assertThat(action.getFeature()).isSameAs(otherFeature));
    }

    @Test
    void importShard_unsupportedCardSharesDomainCardName_onlyUnsupportedCardFails() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        FeatureActionShardImportRequest shard = shardWith("Book of Ava", feature.getDescription());
        ShardCard weapon = shardWith("Book of Ava", feature.getDescription()).getCards().get(0);
        weapon.setCardType("WEAPON");
        shard.setCards(List.of(shard.getCards().get(0), weapon));

        FeatureActionImportResponse response = service.importShard(shard, true);

        assertThat(response.getMatchedCardNames()).containsExactly("Book of Ava");
        assertThat(response.getFailures()).singleElement()
                .satisfies(failure -> assertThat(failure.getReason()).contains("WEAPON"));
    }

    private FeatureActionShardImportRequest shardWith(String cardName, String featureDescription) {
        ShardActionStep step = ShardActionStep.builder()
                .displayOrder(0)
                .stepType(FeatureStepType.NARRATIVE)
                .rendersChip(false)
                .text(featureDescription)
                .build();
        ShardAction action = ShardAction.builder()
                .displayOrder(0)
                .actionType(FeatureActionType.PASSIVE)
                .steps(List.of(step))
                .build();
        ShardFeature shardFeature = ShardFeature.builder()
                .description(featureDescription)
                .actions(List.of(action))
                .build();
        ShardCard shardCard = ShardCard.builder()
                .name(cardName)
                .cardType("DOMAIN")
                .features(List.of(shardFeature))
                .build();
        return FeatureActionShardImportRequest.builder()
                .batchId("DOM-01")
                .cards(List.of(shardCard))
                .build();
    }
}
