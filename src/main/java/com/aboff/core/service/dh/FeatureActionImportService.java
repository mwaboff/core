package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.ShardAction;
import com.aboff.core.model.dto.dh.request.ShardActionStep;
import com.aboff.core.model.dto.dh.request.ShardCard;
import com.aboff.core.model.dto.dh.request.ShardDamage;
import com.aboff.core.model.dto.dh.request.ShardFeature;
import com.aboff.core.model.dto.dh.request.ShardMaterial;
import com.aboff.core.model.dto.dh.request.ShardModifier;
import com.aboff.core.model.dto.dh.request.ShardModifierCondition;
import com.aboff.core.model.dto.dh.request.FeatureActionShardImportRequest;
import com.aboff.core.model.dto.dh.request.ShardSynergyGate;
import com.aboff.core.model.dto.dh.response.FeatureActionImportFailure;
import com.aboff.core.model.dto.dh.response.FeatureActionImportResponse;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureActionStepMaterialRepository;
import com.aboff.core.repository.dh.FeatureActionStepRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Imports one encoded Feature Actions shard, attaching its actions to EXISTING {@code features}
 * rows.
 * <p>
 * This is the D25 import endpoint's backing service: it deliberately never creates a card or a
 * feature, and it deliberately never guesses. Matching is strict and fails loudly, exactly as
 * decided in {@code .research/feature-actions/DB-CONTENT-DRIFT.md} --
 * </p>
 * <ol>
 *   <li>Resolve the shard card to a {@code DomainCard} by name, case-insensitive and
 *       apostrophe-normalized. Zero or more than one match fails the whole card. A card the
 *       shard lists more than once fails every time it is listed.</li>
 *   <li>Align each shard feature to the card's {@code features} rows (via {@code card_features})
 *       by normalized description. Zero or more than one match fails the whole card, and so do
 *       two shard features matching the same row.</li>
 *   <li>Resolve every action's {@code synergy_gate} domain by name, case-insensitive. An unknown
 *       domain fails the whole card.</li>
 *   <li>Only if every feature on a card aligns unambiguously is anything written for it -- a
 *       partially-aligned card writes nothing at all.</li>
 * </ol>
 * <p>
 * Per feature, a write REPLACES the entire action set: existing {@code feature_actions} rows
 * (and their steps/materials, via the {@code ON DELETE CASCADE} FKs the Part A migration
 * declared) are hard-deleted and the shard's actions are inserted fresh. This is an absolute
 * write, not a merge, so re-running the same shard never compounds.
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeatureActionImportService {

    private final DomainCardRepository domainCardRepository;
    private final DomainRepository domainRepository;
    private final FeatureActionRepository featureActionRepository;
    private final FeatureActionStepRepository featureActionStepRepository;
    private final FeatureActionStepMaterialRepository featureActionStepMaterialRepository;

    private static final String SUPPORTED_SHARD_CARD_TYPE = "DOMAIN";

    /**
     * Imports one shard. When {@code dryRun} is true, matching and alignment are fully computed
     * and reported, but nothing is written to the database.
     *
     * @param shard  the parsed shard payload
     * @param dryRun true to compute the diff only; false to write it
     * @return a full accounting of what matched, what was (or would be) written, and every
     *         failure with its reason
     */
    @Transactional
    public FeatureActionImportResponse importShard(FeatureActionShardImportRequest shard, boolean dryRun) {
        // Load every active DomainCard with its features up front. The corpus is 210 domain
        // cards -- small enough to hold in memory for the run and far simpler than resolving
        // each shard card's apostrophe/case-normalized name back to SQL.
        Map<String, List<DomainCard>> cardsByNormalizedName = domainCardRepository.findAll().stream()
                .filter(card -> !card.isDeleted())
                .collect(Collectors.groupingBy(card -> normalizeName(card.getName())));

        Map<String, Domain> domainsByName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        domainRepository.findAll().forEach(domain -> domainsByName.putIfAbsent(domain.getName(), domain));

        Map<String, Long> listingsByNormalizedName = shard.getCards().stream()
                .filter(card -> SUPPORTED_SHARD_CARD_TYPE.equalsIgnoreCase(card.getCardType()))
                .collect(Collectors.groupingBy(card -> normalizeName(card.getName()), Collectors.counting()));

        List<String> matchedCardNames = new ArrayList<>();
        List<FeatureActionImportFailure> failures = new ArrayList<>();
        int featuresWritten = 0;
        int actionsWritten = 0;
        int stepsWritten = 0;
        int materialsWritten = 0;

        for (ShardCard shardCard : shard.getCards()) {
            CardAlignment alignment;
            try {
                alignment = alignCard(shardCard, listingsByNormalizedName, cardsByNormalizedName, domainsByName);
            } catch (CardAlignmentException e) {
                log.warn("Feature action import: card '{}' failed to align: {}", shardCard.getName(), e.getMessage());
                failures.add(FeatureActionImportFailure.builder()
                        .cardName(shardCard.getName())
                        .reason(e.getMessage())
                        .build());
                continue;
            }

            for (Map.Entry<Feature, ShardFeature> entry : alignment.featureAlignments().entrySet()) {
                List<ShardAction> shardActions = entry.getValue().getActions();
                if (shardActions == null) {
                    shardActions = List.of();
                }
                if (!dryRun) {
                    replaceFeatureActions(entry.getKey(), shardActions, domainsByName);
                }
                featuresWritten++;
                actionsWritten += shardActions.size();
                for (ShardAction action : shardActions) {
                    List<ShardActionStep> steps = action.getSteps() == null ? List.of() : action.getSteps();
                    stepsWritten += steps.size();
                    for (ShardActionStep step : steps) {
                        materialsWritten += step.getMaterials() == null ? 0 : step.getMaterials().size();
                    }
                }
            }
            matchedCardNames.add(shardCard.getName());
        }

        log.info("Feature action import ({}): {}/{} cards matched, {} failed, {} features written",
                dryRun ? "DRY RUN" : "WRITE", matchedCardNames.size(), shard.getCards().size(),
                failures.size(), featuresWritten);

        return FeatureActionImportResponse.builder()
                .batchId(shard.getBatchId())
                .dryRun(dryRun)
                .cardsInShard(shard.getCards().size())
                .cardsMatched(matchedCardNames.size())
                .cardsFailed(failures.size())
                .featuresWritten(featuresWritten)
                .actionsWritten(actionsWritten)
                .stepsWritten(stepsWritten)
                .materialsWritten(materialsWritten)
                .matchedCardNames(matchedCardNames)
                .failures(failures)
                .build();
    }

    /**
     * Checks that the shard lists a domain card only once. Replacing the same feature's actions
     * twice in one real run makes the persistence layer throw, which rolls back every card in the
     * shard after a clean dry run.
     *
     * @param shardCard                the shard's card
     * @param listingsByNormalizedName how many times the shard lists each domain card, keyed by
     *                                 normalized name
     * @throws CardAlignmentException if the shard lists this card more than once
     */
    private void requireListedOnce(ShardCard shardCard, Map<String, Long> listingsByNormalizedName) {
        long listings = listingsByNormalizedName.get(normalizeName(shardCard.getName()));
        if (listings > 1) {
            throw new CardAlignmentException("card is listed " + listings
                    + " times in this shard; list it once with all of its features");
        }
    }

    /**
     * Resolves one shard card to exactly one {@code DomainCard} and aligns every one of its
     * features to exactly one of that card's {@code Feature} rows, and checks that every
     * synergy-gate domain those features name exists.
     *
     * @param shardCard                the shard's card
     * @param listingsByNormalizedName how many times the shard lists each domain card, keyed by
     *                                 normalized name
     * @param cardsByNormalizedName    every active domain card, keyed by normalized name
     * @param domainsByName            every domain, keyed case-insensitively by name
     * @return the resolved card and its complete feature alignment
     * @throws CardAlignmentException if the card is listed more than once, the card or any of its
     *                                features do not align unambiguously, or a synergy gate names an
     *                                unknown domain
     */
    private CardAlignment alignCard(
            ShardCard shardCard, Map<String, Long> listingsByNormalizedName,
            Map<String, List<DomainCard>> cardsByNormalizedName, Map<String, Domain> domainsByName) {
        if (!SUPPORTED_SHARD_CARD_TYPE.equalsIgnoreCase(shardCard.getCardType())) {
            throw new CardAlignmentException("card_type '" + shardCard.getCardType()
                    + "' is not supported by this endpoint (only DOMAIN is)");
        }
        requireListedOnce(shardCard, listingsByNormalizedName);

        List<DomainCard> candidates = cardsByNormalizedName.getOrDefault(
                normalizeName(shardCard.getName()), List.of());
        if (candidates.isEmpty()) {
            throw new CardAlignmentException("no active domain card in the database matches this name");
        }
        if (candidates.size() > 1) {
            throw new CardAlignmentException("card name is ambiguous -- " + candidates.size()
                    + " active domain cards share this normalized name");
        }
        DomainCard dbCard = candidates.get(0);

        Map<String, List<Feature>> featuresByNormalizedDescription = dbCard.getFeatures().stream()
                .filter(f -> !f.isDeleted())
                .collect(Collectors.groupingBy(f -> normalizeDescription(f.getDescription())));

        List<ShardFeature> shardFeatures = shardCard.getFeatures() == null ? List.of() : shardCard.getFeatures();
        Map<Feature, ShardFeature> alignments = new HashMap<>();
        for (ShardFeature shardFeature : shardFeatures) {
            String key = normalizeDescription(shardFeature.getDescription());
            List<Feature> matches = featuresByNormalizedDescription.getOrDefault(key, List.of());
            if (matches.isEmpty()) {
                throw new CardAlignmentException("feature with description starting '"
                        + preview(shardFeature.getDescription())
                        + "' does not align to any DB feature row on this card");
            }
            if (matches.size() > 1) {
                throw new CardAlignmentException("feature with description starting '"
                        + preview(shardFeature.getDescription())
                        + "' aligns ambiguously to " + matches.size() + " DB feature rows on this card");
            }
            requireKnownSynergyGateDomains(shardFeature, domainsByName);
            if (alignments.put(matches.get(0), shardFeature) != null) {
                throw new CardAlignmentException("feature with description starting '"
                        + preview(shardFeature.getDescription())
                        + "' appears on more than one shard feature of this card");
            }
        }

        return new CardAlignment(dbCard, alignments);
    }

    /**
     * Checks that every synergy gate on a shard feature names an existing domain, so that an
     * unknown one fails its card before anything is written.
     *
     * @param shardFeature  the shard feature whose actions to check
     * @param domainsByName every domain, keyed case-insensitively by name
     * @throws CardAlignmentException if a synergy gate names an unknown domain
     */
    private void requireKnownSynergyGateDomains(ShardFeature shardFeature, Map<String, Domain> domainsByName) {
        List<ShardAction> shardActions = shardFeature.getActions() == null ? List.of() : shardFeature.getActions();
        for (ShardAction shardAction : shardActions) {
            ShardSynergyGate synergyGate = shardAction.getSynergyGate();
            if (synergyGate != null && !domainsByName.containsKey(synergyGate.getDomain())) {
                throw new CardAlignmentException(
                        "synergy_gate.domain '" + synergyGate.getDomain() + "' does not match any Domain row");
            }
        }
    }

    /**
     * Hard-deletes a feature's existing actions (cascading to steps and materials via the
     * database FK) and inserts the shard's actions fresh.
     * <p>
     * Deliberately a hard delete rather than {@code FeatureAction#softDelete()}: the child tables
     * {@code feature_action_steps} and {@code feature_action_step_materials} have no
     * {@code deleted_at} column of their own and are removed via {@code ON DELETE CASCADE}, so
     * soft-deleting the parent would leave a "soft-deleted" action whose steps no longer exist --
     * an incoherent state. Hard delete is the coherent choice for this authoritative
     * replace-on-reimport writer.
     * </p>
     *
     * @param feature       the DB feature row to replace actions for
     * @param shardActions  the shard's actions for the aligned feature, in display order
     * @param domainsByName every domain, keyed case-insensitively by name
     */
    private void replaceFeatureActions(
            Feature feature, List<ShardAction> shardActions, Map<String, Domain> domainsByName) {
        List<FeatureAction> existing = featureActionRepository
                .findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(feature.getId());
        if (!existing.isEmpty()) {
            featureActionRepository.deleteAll(existing);
        }

        for (ShardAction shardAction : shardActions) {
            FeatureAction action = FeatureAction.builder()
                    .feature(feature)
                    .displayOrder(shardAction.getDisplayOrder())
                    .label(shardAction.getLabel())
                    .actionType(shardAction.getActionType())
                    .trigger(shardAction.getTrigger())
                    .resetCadence(shardAction.getResetCadence())
                    .usesMax(shardAction.getUsesMax())
                    .usesMaxExpression(shardAction.getUsesMaxExpression())
                    .expiresOn(shardAction.getExpiresOn())
                    .consumesUseOn(shardAction.getConsumesUseOn())
                    .requiresGm(shardAction.getRequiresGm() != null && shardAction.getRequiresGm())
                    .vaultOnUse(shardAction.getVaultOnUse() != null && shardAction.getVaultOnUse())
                    .notes(shardAction.getNotes())
                    .build();

            ShardSynergyGate synergyGate = shardAction.getSynergyGate();
            if (synergyGate != null) {
                action.setSynergyGateDomain(domainsByName.get(synergyGate.getDomain()));
                action.setSynergyGateMinCount(synergyGate.getMinCount());
            }

            action = featureActionRepository.save(action);

            List<ShardActionStep> steps = shardAction.getSteps() == null ? List.of() : shardAction.getSteps();
            for (ShardActionStep shardStep : steps) {
                FeatureActionStep step = buildStep(action, shardStep);
                step = featureActionStepRepository.save(step);

                List<ShardMaterial> materials = shardStep.getMaterials() == null ? List.of() : shardStep.getMaterials();
                List<FeatureActionStepMaterial> materialEntities = new ArrayList<>();
                int order = 0;
                for (ShardMaterial shardMaterial : materials) {
                    materialEntities.add(FeatureActionStepMaterial.builder()
                            .step(step)
                            .displayOrder(order++)
                            .resource(shardMaterial.getResource())
                            .amount(shardMaterial.getAmount())
                            .text(shardMaterial.getText())
                            .build());
                }
                if (!materialEntities.isEmpty()) {
                    featureActionStepMaterialRepository.saveAll(materialEntities);
                }
            }
        }
    }

    /**
     * Builds one {@link FeatureActionStep} entity from its shard DTO, embedding the DAMAGE
     * payload and MODIFY_STAT modifier where the step carries them.
     *
     * @param action    the already-saved parent action
     * @param shardStep the shard's step
     * @return the (unsaved) step entity
     */
    private FeatureActionStep buildStep(FeatureAction action, ShardActionStep shardStep) {
        FeatureActionStep.FeatureActionStepBuilder<?, ?> builder = FeatureActionStep.builder()
                .featureAction(action)
                .displayOrder(shardStep.getDisplayOrder())
                .stepType(shardStep.getStepType())
                .rendersChip(shardStep.getRendersChip() != null && shardStep.getRendersChip())
                .repeatable(shardStep.getRepeatable() != null && shardStep.getRepeatable())
                .resource(shardStep.getResource())
                .amount(shardStep.getAmount())
                .amountExpression(shardStep.getAmountExpression())
                .payer(shardStep.getPayer())
                .roller(shardStep.getRoller())
                .rollType(shardStep.getRollType())
                .trait(shardStep.getTrait())
                .difficulty(shardStep.getDifficulty())
                .damageScale(shardStep.getDamageScale())
                .aggregation(shardStep.getAggregation())
                .conditionApplied(shardStep.getConditionApplied())
                .isTemporary(shardStep.getIsTemporary() != null && shardStep.getIsTemporary())
                .substitutesFor(shardStep.getSubstitutesFor())
                .range(shardStep.getRange())
                .choiceGroup(shardStep.getChoiceGroup())
                .choiceOption(shardStep.getChoiceOption())
                .choicePicks(shardStep.getChoicePicks())
                .choicePicksExpression(shardStep.getChoicePicksExpression())
                .choiceAllowRepeats(shardStep.getChoiceAllowRepeats() == null || shardStep.getChoiceAllowRepeats())
                .text(shardStep.getText());

        ShardDamage damage = shardStep.getDamage();
        if (damage != null) {
            builder.damage(DamageRoll.builder()
                    .diceCount(damage.getDiceCount())
                    .diceType(damage.getDiceType())
                    .modifier(damage.getModifier())
                    .damageType(damage.getDamageType())
                    .build())
                    .damageDiceCountExpression(damage.getDiceCountExpression())
                    .damageModifierExpression(damage.getModifierExpression());
        }

        ShardModifier modifier = shardStep.getModifier();
        if (modifier != null) {
            builder.modifierTarget(modifier.getTarget())
                    .modifierOperation(modifier.getOperation())
                    .modifierValue(modifier.getValue())
                    .modifierValueExpression(modifier.getValueExpression());

            ShardModifierCondition condition = modifier.getCondition();
            if (condition != null) {
                builder.modifierConditionStat(condition.getStat())
                        .modifierConditionComparator(condition.getComparator())
                        .modifierConditionValue(condition.getValue());
            }
        }

        return builder.build();
    }

    /**
     * Normalizes a card name for matching: NFKC, curly-to-straight apostrophes, case-folded.
     * The database stores naive title-case ({@code Book Of Ava}) against the shard's printed
     * casing ({@code Book of Ava}), and mixes curly and straight apostrophes -- both measured
     * facts in {@code DB-CONTENT-DRIFT.md}.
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
     * Normalizes feature description text for alignment. Applies exactly the transforms
     * measured in {@code DB-CONTENT-DRIFT.md} to reach 212/230 (92.2%) alignment: NFKC, curly
     * quotes to straight, em/en-dash to hyphen, bullet to hyphen, unescape a literal {@code \n}
     * (the database stores some newlines as a literal backslash-n pair rather than an actual
     * newline character), then collapse all whitespace runs -- including the paragraph breaks
     * that survive the unescape -- to a single space. Deliberately case-sensitive: real content
     * drift (e.g. "Tava's" vs "Tova's") must NOT be normalized away, or the strict alignment
     * would silently paper over the 18 documented exceptions instead of refusing them.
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
     * One card's fully-resolved match: the DB card it resolved to, and a complete
     * feature-to-feature alignment for every feature the shard printed on it.
     *
     * @param dbCard           the resolved database card
     * @param featureAlignments DB feature row -&gt; shard feature it aligned to
     */
    private record CardAlignment(DomainCard dbCard, Map<Feature, ShardFeature> featureAlignments) {
    }

    /**
     * Signals that a card (or one of its features) could not be aligned unambiguously.
     * Carries a human-readable reason and nothing else -- caught once per card in
     * {@link #importShard}, never propagated to the controller.
     */
    private static class CardAlignmentException extends RuntimeException {
        CardAlignmentException(String message) {
            super(message);
        }
    }
}
