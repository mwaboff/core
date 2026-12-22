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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Imports the actions of a batch of domain cards onto their EXISTING {@code features} rows. It
 * never creates a card or a feature, and never guesses which one is meant.
 * <ol>
 *   <li>A card is found by name and each of its features by description. Anything but exactly one
 *       match fails the whole card, as does listing a card or feature twice.</li>
 *   <li>Each action is matched to an existing one of the same {@link Shape}, so that it keeps
 *       its ID and with it what characters have saved for it.</li>
 *   <li>{@link FeatureActionWriter} replaces each feature's actions. Importing the same batch
 *       twice gives the same result as importing it once.</li>
 * </ol>
 * A card that fails writes nothing and does not stop the others.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeatureActionImportService {

    private final DomainCardRepository domainCardRepository;
    private final FeatureRepository featureRepository;
    private final FeatureActionWriter featureActionWriter;

    /**
     * Imports one batch.
     *
     * @param request the cards and their actions
     * @param dryRun  true to check and count everything but write nothing
     * @return what was, or in a dry run would be, written, and every failure with its reason
     */
    @Transactional
    public FeatureActionImportResponse importActions(FeatureActionImportRequest request, boolean dryRun) {
        if (!dryRun) {
            // All at once and before anything reads their actions, which decide the IDs to keep.
            featureRepository.findByFeatureTypeForUpdate(FeatureType.DOMAIN);
        }

        // The catalog has a few hundred domain cards, so loading them all is simpler than
        // repeating the name normalization in SQL.
        Map<String, List<DomainCard>> cardsByName = domainCardRepository.findAll().stream()
                .filter(card -> !card.isDeleted())
                .collect(Collectors.groupingBy(card -> normalizeName(card.getName())));
        Map<String, Long> listingsByName = request.getCards().stream()
                .collect(Collectors.groupingBy(card -> normalizeName(card.getName()), Collectors.counting()));

        List<String> matchedCardNames = new ArrayList<>();
        List<FeatureActionImportFailure> failures = new ArrayList<>();
        int featuresWritten = 0;
        int actionsKept = 0;
        int actionsAdded = 0;
        int actionsRemoved = 0;

        for (FeatureActionImportRequest.Card card : request.getCards()) {
            Map<Feature, List<FeatureActionInput>> actionsByFeature;
            try {
                actionsByFeature = matchCard(card, cardsByName, listingsByName);
            } catch (IllegalStateException e) {
                log.warn("Feature action import: card '{}' failed: {}", card.getName(), e.getMessage());
                failures.add(FeatureActionImportFailure.builder()
                        .cardName(card.getName())
                        .reason(e.getMessage())
                        .build());
                continue;
            }

            for (Map.Entry<Feature, List<FeatureActionInput>> entry : actionsByFeature.entrySet()) {
                Feature feature = entry.getKey();
                List<FeatureActionInput> actions = entry.getValue();
                int kept = (int) actions.stream().map(FeatureActionInput::getId).filter(Objects::nonNull).count();
                featuresWritten++;
                actionsKept += kept;
                actionsAdded += actions.size() - kept;
                actionsRemoved += feature.getActions().size() - kept;
                if (!dryRun) {
                    featureActionWriter.replaceActions(feature, actions);
                }
            }
            matchedCardNames.add(card.getName());
        }

        log.info("Feature action import ({}): {}/{} cards matched, {} actions kept, {} added, {} removed",
                dryRun ? "DRY RUN" : "WRITE", matchedCardNames.size(), request.getCards().size(),
                actionsKept, actionsAdded, actionsRemoved);

        return FeatureActionImportResponse.builder()
                .batchId(request.getBatchId())
                .dryRun(dryRun)
                .cardsInBatch(request.getCards().size())
                .cardsMatched(matchedCardNames.size())
                .cardsFailed(failures.size())
                .featuresWritten(featuresWritten)
                .actionsKept(actionsKept)
                .actionsAdded(actionsAdded)
                .actionsRemoved(actionsRemoved)
                .matchedCardNames(matchedCardNames)
                .failures(failures)
                .build();
    }

    /**
     * Finds the one card and the one feature each part of the input is for, gives every action
     * the ID it should keep, and checks that the result can be written.
     *
     * @param card           the card, as sent
     * @param cardsByName    every active domain card, by normalized name
     * @param listingsByName how many times the batch lists each card, by normalized name
     * @return the actions to write for each feature
     * @throws IllegalStateException if any part of the card cannot be written
     */
    private Map<Feature, List<FeatureActionInput>> matchCard(
            FeatureActionImportRequest.Card card, Map<String, List<DomainCard>> cardsByName,
            Map<String, Long> listingsByName) {
        String name = normalizeName(card.getName());
        long listings = listingsByName.get(name);
        if (listings > 1) {
            throw new IllegalStateException("card is listed " + listings
                    + " times in this batch; list it once with all of its features");
        }

        List<DomainCard> candidates = cardsByName.getOrDefault(name, List.of());
        if (candidates.isEmpty()) {
            throw new IllegalStateException("no active domain card in the database matches this name");
        }
        if (candidates.size() > 1) {
            throw new IllegalStateException("card name is ambiguous -- " + candidates.size()
                    + " active domain cards share this normalized name");
        }

        Map<String, List<Feature>> featuresByDescription = candidates.get(0).getFeatures().stream()
                .filter(feature -> !feature.isDeleted())
                .collect(Collectors.groupingBy(feature -> normalizeDescription(feature.getDescription())));

        Map<Feature, List<FeatureActionInput>> actionsByFeature = new LinkedHashMap<>();
        for (FeatureActionImportRequest.CardFeature cardFeature : card.getFeatures()) {
            String label = "feature with description starting '" + preview(cardFeature.getDescription()) + "' ";
            List<Feature> matches = featuresByDescription.getOrDefault(
                    normalizeDescription(cardFeature.getDescription()), List.of());
            if (matches.isEmpty()) {
                throw new IllegalStateException(label + "does not match any feature of this card");
            }
            if (matches.size() > 1) {
                throw new IllegalStateException(label + "matches " + matches.size() + " features of this card");
            }

            Feature feature = matches.get(0);
            if (actionsByFeature.put(feature, cardFeature.getActions()) != null) {
                throw new IllegalStateException(label + "is listed more than once on this card");
            }
            assignIds(feature, cardFeature.getActions());
            featureActionWriter.requireWritable(feature, cardFeature.getActions());
        }
        return actionsByFeature;
    }

    /**
     * Gives each input the ID of the existing action with the same {@link Shape}, or no ID when
     * there is not exactly one of that shape on both sides.
     *
     * @param feature the feature the actions are for
     * @param inputs  the actions, whose IDs are overwritten
     */
    private void assignIds(Feature feature, List<FeatureActionInput> inputs) {
        Map<Shape, List<Long>> existingIds = feature.getActions().stream().collect(Collectors.groupingBy(
                Shape::of, Collectors.mapping(FeatureAction::getId, Collectors.toList())));
        Map<Shape, Long> inputCounts = inputs.stream()
                .collect(Collectors.groupingBy(Shape::of, Collectors.counting()));

        for (FeatureActionInput input : inputs) {
            Shape shape = Shape.of(input);
            List<Long> ids = existingIds.getOrDefault(shape, List.of());
            input.setId(ids.size() == 1 && inputCounts.get(shape) == 1 ? ids.get(0) : null);
        }
    }

    /**
     * Normalizes a card name for matching: NFKC, curly-to-straight apostrophes, case-folded.
     * Stored names are not consistent about capitals or apostrophes.
     *
     * @param name the raw card name
     * @return the normalized comparison key
     */
    static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        String s = Normalizer.normalize(name, Normalizer.Form.NFKC);
        s = s.replace('’', '\'').replace('‘', '\'');
        return s.trim().toLowerCase();
    }

    /**
     * Normalizes a feature description for matching: NFKC, curly quotes to straight, em/en-dash
     * to hyphen, bullet to hyphen, unescape a literal {@code \n} (some stored newlines are a
     * backslash-n pair rather than a newline character), then collapse every run of whitespace
     * to a single space. Differences in wording or case are left alone, so that a feature whose
     * text has drifted fails rather than being matched by guesswork.
     *
     * @param description the raw feature description
     * @return the normalized comparison key
     */
    static String normalizeDescription(String description) {
        if (description == null) {
            return "";
        }
        String s = Normalizer.normalize(description, Normalizer.Form.NFKC);
        s = s.replace('’', '\'').replace('‘', '\'');
        s = s.replace('“', '"').replace('”', '"');
        s = s.replace('—', '-').replace('–', '-');
        s = s.replace('•', '-').replace('◦', '-').replace('‣', '-');
        s = s.replace("\\n", "\n");
        s = s.replaceAll("\\s+", " ");
        return s.trim();
    }

    /**
     * A short, human-readable snippet of a feature description for failure messages.
     *
     * @param description the full description
     * @return the first 60 characters, ellipsized if longer
     */
    private static String preview(String description) {
        if (description == null) {
            return "";
        }
        String trimmed = description.strip();
        return trimmed.length() <= 60 ? trimmed : trimmed.substring(0, 60) + "...";
    }

    /**
     * What makes an incoming action the same one as an existing action. Everything else, such as
     * wording, amounts, order and {@code endsOn}, can change without costing it its ID.
     */
    private record Shape(
            FeatureActionType actionType, String label, ResetCadence resetCadence,
            Integer usesMax, String usesMaxExpression, List<FeatureStepType> stepTypes) {

        static Shape of(FeatureAction action) {
            return new Shape(action.getActionType(), action.getLabel(), action.getResetCadence(),
                    action.getUsesMax(), action.getUsesMaxExpression(),
                    action.getSteps().stream().map(FeatureActionStep::getStepType).toList());
        }

        static Shape of(FeatureActionInput input) {
            return new Shape(input.getActionType(), input.getLabel(), input.getResetCadence(),
                    input.getUsesMax(), input.getUsesMaxExpression(),
                    input.getSteps().stream().map(FeatureActionStepInput::getStepType).toList());
        }
    }
}
