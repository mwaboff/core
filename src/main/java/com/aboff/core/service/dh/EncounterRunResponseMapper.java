package com.aboff.core.service.dh;

import com.aboff.core.model.dh.ImprovisedTierStatistics;
import com.aboff.core.model.dto.dh.response.AdversaryResponse;
import com.aboff.core.model.dto.dh.response.EncounterResponse;
import com.aboff.core.model.dto.dh.response.EncounterRunResponse;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Condition;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.entity.dh.EncounterRunAdversary;
import com.aboff.core.model.entity.dh.EncounterRunAdversaryCondition;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryConditionRepository;
import com.aboff.core.util.ContentRedaction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns an {@link EncounterRun} into the answer clients read.
 * <p>
 * <strong>SRD gating.</strong> {@link #toAdversaryStatBlock} applies
 * {@link ContentAccessService#mayView(Boolean, Boolean)} and {@link ContentRedaction#stub} itself
 * rather than delegating to {@code AdversaryService}'s own (private) {@code toResponse} -- that
 * method reads {@code adversary.getFeatures()}/{@code getExperiences()} directly, while this
 * class deliberately batch-loads both across every instance in a run first (see
 * {@link #toAdversaryStatBlock}'s javadoc) to avoid one lazy-collection query per instance.
 * Delegating would mean either reintroducing that N+1 or threading the batched sets through a
 * shape {@code AdversaryService} does not expose, so the same gate/stub primitives every other
 * {@code toResponse} funnel uses are applied here directly instead.
 * </p>
 */
@Component
@RequiredArgsConstructor
class EncounterRunResponseMapper {

    private final AdversaryRepository adversaryRepository;
    private final EncounterRunAdversaryConditionRepository runConditionRepository;
    private final AdversaryService adversaryService;
    private final EnvironmentService environmentService;
    private final ContentAccessService contentAccessService;

    /**
     * Converts a run to its response DTO, with the full stat blocks of its adversaries and its
     * environment.
     *
     * @param run The run entity
     * @return The response DTO
     */
    EncounterRunResponse toResponse(EncounterRun run) {
        return toResponse(run, true, loadConditionsByInstanceId(List.of(run)));
    }

    /**
     * Converts runs to response DTOs for a list, without stat blocks. The number of queries does not
     * depend on the number of runs.
     *
     * @param runs The run entities, with their encounters and adversaries loaded
     * @return The response DTOs, in the same order
     */
    List<EncounterRunResponse> toListResponses(List<EncounterRun> runs) {
        Map<Long, List<EncounterRunAdversaryCondition>> conditionsByInstanceId = loadConditionsByInstanceId(runs);
        return runs.stream().map(run -> toResponse(run, false, conditionsByInstanceId)).toList();
    }

    /**
     * Converts an EncounterRun entity to its response DTO.
     *
     * @param run The run entity
     * @param expandStatBlocks Whether to include the full stat blocks of the adversaries and the
     *                         environment
     * @param conditionsByInstanceId The conditions in the run, keyed by run adversary ID
     * @return The response DTO
     */
    private EncounterRunResponse toResponse(EncounterRun run, boolean expandStatBlocks,
            Map<Long, List<EncounterRunAdversaryCondition>> conditionsByInstanceId) {
        // Only expanding requests batch-load features/experiences -- the unexpanded list
        // endpoint never touches these repositories at all.
        List<Long> adversaryIds = expandStatBlocks ? distinctAdversaryIds(run) : List.of();
        Map<Long, Set<Feature>> featuresByAdversaryId = loadFeaturesByAdversaryId(adversaryIds);
        Map<Long, Set<Experience>> experiencesByAdversaryId = loadExperiencesByAdversaryId(adversaryIds);

        EncounterRunResponse.EncounterRunResponseBuilder builder = EncounterRunResponse.builder()
                .id(run.getId())
                .encounterId(run.getEncounter().getId())
                .encounterName(encounterNameOf(run))
                .environmentId(run.getEnvironment() != null ? run.getEnvironment().getId() : null)
                .campaignId(run.getCampaign() != null ? run.getCampaign().getId() : null)
                .startedById(run.getStartedBy().getId())
                .status(run.getStatus())
                .partySize(run.getPartySize())
                .adjustmentBonusDamage(run.getAdjustmentBonusDamage())
                .startedAt(run.getStartedAt())
                .endedAt(run.getEndedAt())
                .createdAt(run.getCreatedAt())
                .lastModifiedAt(run.getLastModifiedAt());

        if (expandStatBlocks && run.getEnvironment() != null) {
            builder.environment(environmentService.toResponse(run.getEnvironment(), Set.of("features")));
        }

        List<EncounterRunResponse.EncounterRunAdversaryResponse> adversaries =
                run.getEncounterRunAdversaries().stream()
                        .sorted(Comparator.comparing(EncounterRunAdversary::getDisplayOrder)
                                .thenComparing(EncounterRunAdversary::getId))
                        .map(instance -> toRunAdversaryResponse(
                                instance, expandStatBlocks, featuresByAdversaryId, experiencesByAdversaryId,
                                conditionsByInstanceId.getOrDefault(instance.getId(), List.of())))
                        .toList();
        builder.adversaries(adversaries);

        return builder.build();
    }

    /**
     * Converts an EncounterRunAdversary entity to its nested response DTO.
     *
     * @param instance The run adversary instance
     * @param expandAdversary Whether to include the full adversary stat block
     * @param featuresByAdversaryId Each referenced adversary's features, keyed by adversary ID,
     *                              batch-loaded by the caller
     * @param experiencesByAdversaryId Each referenced adversary's experiences, keyed by
     *                                 adversary ID, batch-loaded by the caller
     * @param conditions The conditions on this instance
     * @return The nested response DTO
     */
    private EncounterRunResponse.EncounterRunAdversaryResponse toRunAdversaryResponse(
            EncounterRunAdversary instance, boolean expandAdversary,
            Map<Long, Set<Feature>> featuresByAdversaryId, Map<Long, Set<Experience>> experiencesByAdversaryId,
            List<EncounterRunAdversaryCondition> conditions) {

        Adversary adversary = instance.getAdversary();

        EncounterRunResponse.EncounterRunAdversaryResponse.EncounterRunAdversaryResponseBuilder builder =
                EncounterRunResponse.EncounterRunAdversaryResponse.builder()
                        .id(instance.getId())
                        .adversaryId(adversary.getId())
                        .label(instance.getLabel())
                        .tierOverride(instance.getTierOverride())
                        .hitPointsMarked(instance.getHitPointsMarked())
                        .hitPointMax(adversary.getHitPointMax())
                        .stressMarked(instance.getStressMarked())
                        .stressMax(adversary.getStressMax())
                        .isDefeated(instance.getIsDefeated())
                        .note(instance.getNote())
                        .tokens(instance.getTokens())
                        .spotlightsTaken(instance.getSpotlightsTaken())
                        .conditions(conditions.stream().map(this::toRunConditionResponse).toList())
                        .displayOrder(instance.getDisplayOrder());

        if (expandAdversary) {
            builder.adversary(toAdversaryStatBlock(
                    adversary,
                    featuresByAdversaryId.getOrDefault(adversary.getId(), Set.of()),
                    experiencesByAdversaryId.getOrDefault(adversary.getId(), Set.of())));
        }

        ImprovisedTierStatistics.forTier(instance.getTierOverride()).ifPresent(stats ->
                builder.retieredStatistics(EncounterResponse.RetieredStatisticsResponse.builder()
                        .tier(stats.tier())
                        .attackModifier(stats.attackModifier())
                        .difficulty(stats.difficulty())
                        .majorThreshold(stats.majorThreshold())
                        .severeThreshold(stats.severeThreshold())
                        .damageDiceRange(stats.damageDiceRange())
                        .build()));

        return builder.build();
    }

    /**
     * Converts a condition on a run adversary to its nested response DTO.
     *
     * @param runCondition The condition on the adversary
     * @return The nested response DTO
     */
    private EncounterRunResponse.EncounterRunConditionResponse toRunConditionResponse(
            EncounterRunAdversaryCondition runCondition) {
        Condition condition = runCondition.getCondition();
        boolean mayView = condition == null
                || contentAccessService.mayView(condition.getIsOfficial(), condition.getSrd());

        return EncounterRunResponse.EncounterRunConditionResponse.builder()
                .id(runCondition.getId())
                .conditionId(condition != null ? condition.getId() : null)
                .name(mayView ? runCondition.displayName() : null)
                .build();
    }

    /**
     * Builds an adversary's full stat block for the run view: enough for a GM to actually run
     * the fight, including its Features (passives/actions/reactions) and Experiences -- without
     * them, the GM has thresholds and a weapon line but none of the abilities that make the
     * adversary play differently from any other.
     * <p>
     * {@code features} and {@code experiences} are batch-loaded by the caller ({@link #toResponse})
     * rather than read off {@code adversary} directly, since {@link Adversary#getFeatures()} and
     * {@link Adversary#getExperiences()} are lazy {@code @ManyToMany} collections that a run with
     * many instances would otherwise trigger once per instance.
     * </p>
     * <p>
     * Gated the same way {@code AdversaryService#toResponse} gates its own adversaries -- a run
     * is visible to any GM tagged to its campaign or any MODERATOR (see the class javadoc on
     * authorization), neither of which implies ADMIN/OWNER or an SRD grant, so a licensing-gated
     * adversary must still redact to a stub here rather than leaking its full stat block to
     * whoever can merely see the run.
     * </p>
     *
     * @param adversary The catalog adversary
     * @param features The adversary's features, already loaded
     * @param experiences The adversary's experiences, already loaded
     * @return The adversary's stat block, or a redacted stub if the caller may not view it
     */
    private AdversaryResponse toAdversaryStatBlock(Adversary adversary, Set<Feature> features, Set<Experience> experiences) {
        if (!contentAccessService.mayView(adversary.getIsOfficial(), adversary.getSrd())) {
            return ContentRedaction.stub(AdversaryResponse::new, adversary.getId(),
                    adversary.getExpansion() != null ? adversary.getExpansion().getName() : null);
        }

        AdversaryResponse.AdversaryResponseBuilder builder = AdversaryResponse.builder()
                .id(adversary.getId())
                .name(adversary.getName())
                .tier(adversary.getTier())
                .adversaryType(adversary.getAdversaryType())
                .description(adversary.getDescription())
                .motivesAndTactics(adversary.getMotivesAndTactics())
                .difficulty(adversary.getDifficulty())
                .majorThreshold(adversary.getMajorThreshold())
                .severeThreshold(adversary.getSevereThreshold())
                .hitPointMax(adversary.getHitPointMax())
                .stressMax(adversary.getStressMax())
                .attackModifier(adversary.getAttackModifier())
                .weaponName(adversary.getWeaponName())
                .attackRange(adversary.getAttackRange());

        if (adversary.getDamage() != null) {
            builder.damage(AdversaryResponse.DamageRollResponse.builder()
                    .diceCount(adversary.getDamage().getDiceCount())
                    .diceType(adversary.getDamage().getDiceType())
                    .modifier(adversary.getDamage().getModifier())
                    .damageType(adversary.getDamage().getDamageType())
                    .notation(adversary.getDamage().toNotation())
                    .build());
        }

        if (!experiences.isEmpty()) {
            builder.experienceIds(experiences.stream().map(Experience::getId).collect(Collectors.toSet()));
            builder.experiences(adversaryService.toExperienceResponses(experiences));
        }

        if (!features.isEmpty()) {
            builder.featureIds(features.stream().map(Feature::getId).collect(Collectors.toSet()));
            builder.features(adversaryService.toFeatureResponses(features, Set.of()));
        }

        return builder.build();
    }

    /**
     * Collects the distinct catalog adversary IDs referenced by a run's instances.
     * <p>
     * A run can hold multiple instances of the same adversary (e.g. three copies of the same
     * minion), so this dedupes before the batch-load queries in {@link #loadFeaturesByAdversaryId}
     * and {@link #loadExperiencesByAdversaryId} -- each distinct adversary is loaded once,
     * regardless of how many run instances reference it.
     * </p>
     *
     * @param run The run whose instances to scan
     * @return The distinct adversary IDs
     */
    private List<Long> distinctAdversaryIds(EncounterRun run) {
        return run.getEncounterRunAdversaries().stream()
                .map(instance -> instance.getAdversary().getId())
                .distinct()
                .toList();
    }

    /**
     * Batch-loads the given adversaries' features, keyed by adversary ID.
     *
     * @param adversaryIds The adversary IDs to load; an empty list short-circuits to no query
     * @return Each adversary's features, keyed by adversary ID
     */
    private Map<Long, Set<Feature>> loadFeaturesByAdversaryId(List<Long> adversaryIds) {
        if (adversaryIds.isEmpty()) {
            return Map.of();
        }
        return adversaryRepository.findAllByIdInWithFeatures(adversaryIds).stream()
                .collect(Collectors.toMap(Adversary::getId, Adversary::getFeatures));
    }

    /**
     * Batch-loads the given adversaries' experiences, keyed by adversary ID.
     *
     * @param adversaryIds The adversary IDs to load; an empty list short-circuits to no query
     * @return Each adversary's experiences, keyed by adversary ID
     */
    private Map<Long, Set<Experience>> loadExperiencesByAdversaryId(List<Long> adversaryIds) {
        if (adversaryIds.isEmpty()) {
            return Map.of();
        }
        return adversaryRepository.findAllByIdInWithExperiences(adversaryIds).stream()
                .collect(Collectors.toMap(Adversary::getId, Adversary::getExperiences));
    }

    /**
     * Loads the conditions on every adversary of the given runs in one query, keyed by run
     * adversary ID.
     *
     * @param runs The runs; an empty list short-circuits to no query
     * @return Each run adversary's conditions, oldest first; one without conditions has no entry
     */
    private Map<Long, List<EncounterRunAdversaryCondition>> loadConditionsByInstanceId(List<EncounterRun> runs) {
        if (runs.isEmpty()) {
            return Map.of();
        }
        return runConditionRepository.findByRunIds(runs.stream().map(EncounterRun::getId).toList()).stream()
                .collect(Collectors.groupingBy(condition -> condition.getEncounterRunAdversary().getId()));
    }

    /**
     * Extracts a run's source encounter's name.
     *
     * @param run The run
     * @return The name, or null if the encounter is licensed content the caller may not view
     */
    private String encounterNameOf(EncounterRun run) {
        Encounter encounter = run.getEncounter();
        return contentAccessService.mayView(encounter.getIsOfficial(), encounter.getSrd()) ? encounter.getName() : null;
    }
}
