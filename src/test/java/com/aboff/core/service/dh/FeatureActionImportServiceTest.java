package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.FeatureActionImportRequest;
import com.aboff.core.model.dto.dh.request.FeatureActionInput;
import com.aboff.core.model.dto.dh.request.FeatureActionStepInput;
import com.aboff.core.model.dto.dh.response.FeatureActionImportFailure;
import com.aboff.core.model.dto.dh.response.FeatureActionImportResponse;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.FeatureRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FeatureActionImportService}: how cards, features and actions are matched
 * to existing ones, and that a card which cannot be matched exactly is never written.
 */
@ExtendWith(MockitoExtension.class)
class FeatureActionImportServiceTest {

    private static final String CARD_NAME = "Lantern of Glass";

    @Mock
    private DomainCardRepository domainCardRepository;
    @Mock
    private FeatureRepository featureRepository;
    @Mock
    private FeatureActionWriter featureActionWriter;

    @InjectMocks
    private FeatureActionImportService service;

    private DomainCard card;
    private Feature feature;

    @BeforeEach
    void setUp() {
        feature = feature(10L, "Example text. More text.");
        card = card(1L, "Lantern Of Glass", feature);
    }

    // ==================== normalizeName ====================

    @Test
    void normalizeName_isCaseInsensitive() {
        assertThat(FeatureActionImportService.normalizeName("Lantern Of Glass"))
                .isEqualTo(FeatureActionImportService.normalizeName("lantern of glass"));
    }

    @Test
    void normalizeName_normalizesCurlyApostrophes() {
        assertThat(FeatureActionImportService.normalizeName("A Tinker’s Oath"))
                .isEqualTo(FeatureActionImportService.normalizeName("A Tinker'S Oath"));
    }

    @Test
    void normalizeName_handlesNull() {
        assertThat(FeatureActionImportService.normalizeName(null)).isEmpty();
    }

    // ==================== normalizeDescription ====================

    @Test
    void normalizeDescription_collapsesWhitespaceAndUnescapesLiteralNewline() {
        String sentStyle = "Line one.\n\nLine two.";
        String storedStyle = "Line one.\\nLine two.";
        // Both reduce to the same whitespace-collapsed string once the literal "\n" is unescaped.
        assertThat(FeatureActionImportService.normalizeDescription(sentStyle))
                .isEqualTo(FeatureActionImportService.normalizeDescription(storedStyle));
    }

    @Test
    void normalizeDescription_normalizesCurlyQuotesDashesAndBullets() {
        String curly = "‘Hi’ — the • point";
        String straight = "'Hi' - the - point";
        assertThat(FeatureActionImportService.normalizeDescription(curly)).isEqualTo(straight);
    }

    @Test
    void normalizeDescription_isCaseSensitive() {
        assertThat(FeatureActionImportService.normalizeDescription("Example's Text"))
                .isNotEqualTo(FeatureActionImportService.normalizeDescription("example's text"));
    }

    @Test
    void normalizeDescription_handlesNull() {
        assertThat(FeatureActionImportService.normalizeDescription(null)).isEmpty();
    }

    // ==================== matching cards and features ====================

    @Test
    void importActions_DryRun_ReportsWithoutWriting() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        FeatureActionImportResponse response = service.importActions(request(CARD_NAME, feature), true);

        assertThat(response.isDryRun()).isTrue();
        assertThat(response.getCardsInBatch()).isEqualTo(1);
        assertThat(response.getCardsMatched()).isEqualTo(1);
        assertThat(response.getFeaturesWritten()).isEqualTo(1);
        assertThat(response.getActionsAdded()).isEqualTo(1);
        assertThat(response.getMatchedCardNames()).containsExactly(CARD_NAME);
        assertThat(response.getFailures()).isEmpty();
        verify(featureActionWriter, never()).replaceActions(any(), any());
        verifyNoInteractions(featureRepository);
    }

    @Test
    void importActions_RealRun_WritesEachFeature() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        FeatureActionImportRequest request = request(CARD_NAME, feature);

        FeatureActionImportResponse response = service.importActions(request, false);

        assertThat(response.isDryRun()).isFalse();
        assertThat(response.getCardsMatched()).isEqualTo(1);
        verify(featureActionWriter).replaceActions(
                feature, request.getCards().get(0).getFeatures().get(0).getActions());
    }

    @Test
    void importActions_NameDiffersInCaseAndApostrophe_StillMatches() {
        DomainCard oath = card(3L, "A Tinker’S Oath", feature);
        when(domainCardRepository.findAll()).thenReturn(List.of(oath));

        assertThat(service.importActions(request("A Tinker's Oath", feature), true).getCardsMatched()).isEqualTo(1);
    }

    @Test
    void importActions_UnknownCardName_Fails() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        assertOnlyFailure(service.importActions(request("No Such Card", feature), false),
                "No Such Card", "no active domain card");
    }

    @Test
    void importActions_TwoCardsShareTheName_Fails() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card, card(2L, "Lantern Of Glass")));

        assertOnlyFailure(service.importActions(request(CARD_NAME, feature), false), CARD_NAME, "ambiguous");
    }

    @Test
    void importActions_DeletedCardAndFeature_AreNotMatched() {
        DomainCard deletedCard = card(2L, "Lantern Of Glass", feature);
        deletedCard.softDelete();
        Feature deletedFeature = feature(11L, feature.getDescription());
        deletedFeature.softDelete();
        card.setFeatures(Set.of(feature, deletedFeature));
        when(domainCardRepository.findAll()).thenReturn(List.of(card, deletedCard));

        service.importActions(request(CARD_NAME, feature), false);

        verify(featureActionWriter).replaceActions(same(feature), any());
    }

    @Test
    void importActions_UnknownFeatureDescription_FailsTheWholeCard() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        FeatureActionImportRequest request =
                request(CARD_NAME, feature, feature(99L, "Text that is not on the card."));

        assertOnlyFailure(service.importActions(request, false), CARD_NAME, "does not match any feature");
    }

    @Test
    void importActions_TwoFeaturesShareTheDescription_Fails() {
        card.setFeatures(Set.of(feature, feature(11L, feature.getDescription())));
        when(domainCardRepository.findAll()).thenReturn(List.of(card));

        assertOnlyFailure(service.importActions(request(CARD_NAME, feature), false), CARD_NAME, "matches 2 features");
    }

    @Test
    void importActions_SameFeatureListedTwice_Fails() {
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
        // Differs only in whitespace, so it is the same feature after normalization.
        FeatureActionImportRequest request =
                request(CARD_NAME, feature, feature(10L, "Example text.\n\nMore text."));

        assertOnlyFailure(service.importActions(request, false), CARD_NAME, "listed more than once");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void importActions_SameCardListedTwice_FailsEveryCopyButNotOtherCards(boolean dryRun) {
        Feature otherFeature = feature(20L, "Another feature.");
        when(domainCardRepository.findAll()).thenReturn(List.of(card, card(2L, "Paper Moon", otherFeature)));
        FeatureActionImportRequest request = batch(
                request(CARD_NAME, feature), request("Paper Moon", otherFeature), request("LANTERN OF GLASS", feature));

        FeatureActionImportResponse response = service.importActions(request, dryRun);

        assertThat(response.getMatchedCardNames()).containsExactly("Paper Moon");
        assertThat(response.getFailures()).extracting(FeatureActionImportFailure::getCardName)
                .containsExactly(CARD_NAME, "LANTERN OF GLASS");
        assertThat(response.getFailures())
                .allSatisfy(failure -> assertThat(failure.getReason()).contains("listed 2 times"));
        verify(featureActionWriter, never()).replaceActions(same(feature), any());
        verify(featureActionWriter, times(dryRun ? 0 : 1)).replaceActions(any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void importActions_WriterRejectsAFeature_FailsThatCardOnly(boolean dryRun) {
        Feature otherFeature = feature(20L, "Another feature.");
        when(domainCardRepository.findAll()).thenReturn(List.of(card, card(2L, "Paper Moon", otherFeature)));
        doThrow(new IllegalStateException("not writable")).when(featureActionWriter)
                .requireWritable(same(feature), any());

        FeatureActionImportResponse response = service.importActions(
                batch(request(CARD_NAME, feature), request("Paper Moon", otherFeature)), dryRun);

        assertThat(response.getMatchedCardNames()).containsExactly("Paper Moon");
        assertThat(response.getFailures()).singleElement()
                .satisfies(failure -> assertThat(failure.getReason()).isEqualTo("not writable"));
        verify(featureActionWriter, never()).replaceActions(same(feature), any());
    }

    // ==================== matching actions ====================

    @Test
    void importActions_ActionsReorderedAndEdited_KeepTheirIds() {
        existingActions(
                existing(101L, "First", FeatureStepType.ROLL, FeatureStepType.DAMAGE),
                existing(102L, "Second", FeatureStepType.NARRATIVE));
        FeatureActionInput second = input("Second", FeatureStepType.NARRATIVE);
        second.setNotes("Reworded.");
        second.setEndsOn(ResetCadence.LONG_REST);
        FeatureActionInput first = input("First", FeatureStepType.ROLL, FeatureStepType.DAMAGE);

        FeatureActionImportResponse response = importOnto(second, first);

        assertThat(second.getId()).isEqualTo(102L);
        assertThat(first.getId()).isEqualTo(101L);
        assertCounts(response, 2, 0, 0);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("shapeChanges")
    void importActions_ActionChangesShape_IsReplaced(String change, Consumer<FeatureActionInput> mutation) {
        existingActions(existing(101L, "Example", FeatureStepType.ROLL, FeatureStepType.DAMAGE));
        FeatureActionInput input = input("Example", FeatureStepType.ROLL, FeatureStepType.DAMAGE);
        mutation.accept(input);

        FeatureActionImportResponse response = importOnto(input);

        assertThat(input.getId()).isNull();
        assertCounts(response, 0, 1, 1);
    }

    static Stream<Arguments> shapeChanges() {
        return Stream.of(
                shapeChange("type", a -> a.setActionType(FeatureActionType.TOGGLE)),
                shapeChange("label", a -> a.setLabel("Other")),
                shapeChange("cadence", a -> a.setResetCadence(ResetCadence.ANY_REST)),
                shapeChange("use limit", a -> a.setUsesMax(2)),
                shapeChange("use limit expression", a -> a.setUsesMaxExpression("example")),
                shapeChange("step types", a -> a.getSteps().get(1).setStepType(FeatureStepType.NARRATIVE)),
                shapeChange("step order", a -> a.setSteps(a.getSteps().reversed())),
                shapeChange("step count", a -> a.setSteps(a.getSteps().subList(0, 1))));
    }

    @Test
    void importActions_TwoActionsOfOneShape_AreReplacedRatherThanGuessedAt() {
        existingActions(existing(101L, null, FeatureStepType.ROLL), existing(102L, null, FeatureStepType.ROLL));
        FeatureActionInput first = input(null, FeatureStepType.ROLL);
        FeatureActionInput second = input(null, FeatureStepType.ROLL);

        FeatureActionImportResponse response = importOnto(first, second);

        assertThat(first.getId()).isNull();
        assertThat(second.getId()).isNull();
        assertCounts(response, 0, 2, 2);
    }

    @Test
    void importActions_ASecondActionOfTheShapeIsAdded_NeitherTakesTheId() {
        existingActions(existing(101L, null, FeatureStepType.ROLL));
        FeatureActionInput first = input(null, FeatureStepType.ROLL);
        FeatureActionInput second = input(null, FeatureStepType.ROLL);

        importOnto(first, second);

        assertThat(first.getId()).isNull();
        assertThat(second.getId()).isNull();
    }

    @Test
    void importActions_IgnoresIdsInTheRequest() {
        existingActions(existing(101L, "Example", FeatureStepType.ROLL));
        FeatureActionInput changed = input("Changed", FeatureStepType.ROLL);
        changed.setId(101L);

        importOnto(changed);

        assertThat(changed.getId()).isNull();
    }

    @Test
    void importActions_EmptyList_RemovesEveryAction() {
        existingActions(existing(101L, "Example", FeatureStepType.ROLL));

        assertCounts(importOnto(), 0, 0, 1);
    }

    // ==================== helpers ====================

    private void existingActions(FeatureAction... actions) {
        feature.setActions(List.of(actions));
        when(domainCardRepository.findAll()).thenReturn(List.of(card));
    }

    private FeatureActionImportResponse importOnto(FeatureActionInput... inputs) {
        FeatureActionImportRequest request = request(CARD_NAME, feature);
        request.getCards().get(0).getFeatures().get(0).setActions(List.of(inputs));
        return service.importActions(request, true);
    }

    private void assertOnlyFailure(FeatureActionImportResponse response, String cardName, String reason) {
        assertThat(response.getCardsMatched()).isZero();
        assertThat(response.getFeaturesWritten()).isZero();
        assertThat(response.getCardsFailed()).isEqualTo(1);
        assertThat(response.getFailures()).singleElement().satisfies(failure -> {
            assertThat(failure.getCardName()).isEqualTo(cardName);
            assertThat(failure.getReason()).contains(reason);
        });
        verify(featureActionWriter, never()).replaceActions(any(), any());
    }

    private static void assertCounts(FeatureActionImportResponse response, int kept, int added, int removed) {
        assertThat(response.getActionsKept()).isEqualTo(kept);
        assertThat(response.getActionsAdded()).isEqualTo(added);
        assertThat(response.getActionsRemoved()).isEqualTo(removed);
    }

    private static Arguments shapeChange(String change, Consumer<FeatureActionInput> mutation) {
        return arguments(change, mutation);
    }

    private static DomainCard card(Long id, String name, Feature... features) {
        return DomainCard.builder().id(id).name(name).isOfficial(true).features(Set.of(features)).build();
    }

    private static Feature feature(Long id, String description) {
        return Feature.builder().id(id).featureType(FeatureType.DOMAIN).description(description).build();
    }

    private static FeatureAction existing(Long id, String label, FeatureStepType... steps) {
        return FeatureAction.builder()
                .id(id)
                .label(label)
                .actionType(FeatureActionType.ACTIVE)
                .steps(Arrays.stream(steps)
                        .<FeatureActionStep>map(type -> FeatureActionStep.builder().stepType(type).build())
                        .toList())
                .build();
    }

    private static FeatureActionInput input(String label, FeatureStepType... steps) {
        return FeatureActionInput.builder()
                .label(label)
                .actionType(FeatureActionType.ACTIVE)
                .steps(Arrays.stream(steps)
                        .map(type -> FeatureActionStepInput.builder().stepType(type).build())
                        .toList())
                .build();
    }

    private static FeatureActionImportRequest request(String cardName, Feature... features) {
        return FeatureActionImportRequest.builder()
                .batchId("TEST-01")
                .cards(List.of(FeatureActionImportRequest.Card.builder()
                        .name(cardName)
                        .features(Arrays.stream(features)
                                .map(feature -> FeatureActionImportRequest.CardFeature.builder()
                                        .description(feature.getDescription())
                                        .actions(List.of(input(null, FeatureStepType.NARRATIVE)))
                                        .build())
                                .toList())
                        .build()))
                .build();
    }

    private static FeatureActionImportRequest batch(FeatureActionImportRequest... requests) {
        List<FeatureActionImportRequest.Card> cards = new ArrayList<>();
        for (FeatureActionImportRequest request : requests) {
            cards.addAll(request.getCards());
        }
        return FeatureActionImportRequest.builder().batchId("TEST-01").cards(cards).build();
    }
}
