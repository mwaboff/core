package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.response.FeatureActionResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionStepMaterialResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionStepResponse;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureActionStepMaterialRepository;
import com.aboff.core.repository.dh.FeatureActionStepRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service for resolving a {@code Feature}'s actions -- its steps and, where the step is a
 * {@code CRAFT} step, that step's material bill -- for the {@code ?expand=actions} response
 * expansion. See {@link com.aboff.core.model.entity.dh.FeatureAction}'s javadoc for what an
 * action row represents.
 * <p>
 * Nothing here writes data: Phase 1 only models the shape and exposes it for reading. Import and
 * per-character use tracking are separate, later concerns.
 * </p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FeatureActionService {

    private final FeatureActionRepository featureActionRepository;
    private final FeatureActionStepRepository featureActionStepRepository;
    private final FeatureActionStepMaterialRepository featureActionStepMaterialRepository;

    /**
     * Loads a feature's actions, with their steps and each step's material bill, ordered by
     * {@code displayOrder} ascending at every level.
     * <p>
     * Runs three batched queries (actions, then all their steps, then all those steps'
     * materials) rather than navigating the entity graph lazily, so that a feature with many
     * actions costs a constant three round trips instead of one per action/step.
     * </p>
     *
     * @param featureId The owning feature's ID
     * @return The feature's non-deleted actions, each fully populated with its steps and their
     *         materials; empty if the feature has no actions
     */
    @Transactional(readOnly = true)
    public List<FeatureActionResponse> resolveActions(Long featureId) {
        List<FeatureAction> actions = featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(featureId);
        if (actions.isEmpty()) {
            return List.of();
        }

        List<Long> actionIds = actions.stream().map(FeatureAction::getId).toList();
        List<FeatureActionStep> steps = featureActionStepRepository.findByFeatureActionIdInOrderByDisplayOrder(actionIds);

        List<Long> stepIds = steps.stream().map(FeatureActionStep::getId).toList();
        List<FeatureActionStepMaterial> materials = stepIds.isEmpty()
                ? List.of()
                : featureActionStepMaterialRepository.findByStepIdInOrderByDisplayOrder(stepIds);

        // LinkedHashMap grouping preserves each group's relative order from the already-sorted
        // source lists (both queries ORDER BY the owning ID first), so no re-sorting is needed.
        Map<Long, List<FeatureActionStepMaterial>> materialsByStepId = materials.stream()
                .collect(Collectors.groupingBy(m -> m.getStep().getId(), LinkedHashMap::new, Collectors.toList()));

        Map<Long, List<FeatureActionStep>> stepsByActionId = steps.stream()
                .collect(Collectors.groupingBy(s -> s.getFeatureAction().getId(), LinkedHashMap::new, Collectors.toList()));

        return actions.stream()
                .map(action -> toResponse(action, stepsByActionId.getOrDefault(action.getId(), List.of()), materialsByStepId))
                .toList();
    }

    /**
     * Converts a FeatureAction entity, plus its already-resolved steps, into a response DTO.
     *
     * @param action The action entity
     * @param steps The action's steps, already ordered by {@code displayOrder}
     * @param materialsByStepId Every resolved step's material lines, keyed by step ID
     * @return FeatureActionResponse DTO
     */
    private FeatureActionResponse toResponse(
            FeatureAction action, List<FeatureActionStep> steps, Map<Long, List<FeatureActionStepMaterial>> materialsByStepId) {
        return FeatureActionResponse.builder()
                .id(action.getId())
                .displayOrder(action.getDisplayOrder())
                .label(action.getLabel())
                .actionType(action.getActionType())
                .trigger(action.getTrigger())
                .resetCadence(action.getResetCadence())
                .usesMax(action.getUsesMax())
                .usesMaxExpression(action.getUsesMaxExpression())
                .expiresOn(action.getExpiresOn())
                .consumesUseOn(action.getConsumesUseOn())
                .requiresGm(action.getRequiresGm())
                .vaultOnUse(action.getVaultOnUse())
                .synergyGateDomainId(action.getSynergyGateDomain() == null ? null : action.getSynergyGateDomain().getId())
                .synergyGateMinCount(action.getSynergyGateMinCount())
                .notes(action.getNotes())
                .createdAt(action.getCreatedAt())
                .lastModifiedAt(action.getLastModifiedAt())
                .deletedAt(action.getDeletedAt())
                .steps(steps.stream().map(step -> toStepResponse(step, materialsByStepId)).toList())
                .build();
    }

    /**
     * Converts a FeatureActionStep entity into a response DTO, attaching its material bill when
     * present.
     *
     * @param step The step entity
     * @param materialsByStepId Every resolved step's material lines, keyed by step ID
     * @return FeatureActionStepResponse DTO
     */
    private FeatureActionStepResponse toStepResponse(FeatureActionStep step, Map<Long, List<FeatureActionStepMaterial>> materialsByStepId) {
        List<FeatureActionStepMaterial> materials = materialsByStepId.get(step.getId());

        return FeatureActionStepResponse.builder()
                .id(step.getId())
                .displayOrder(step.getDisplayOrder())
                .stepType(step.getStepType())
                .rendersChip(step.getRendersChip())
                .repeatable(step.getRepeatable())
                .resource(step.getResource())
                .amount(step.getAmount())
                .amountExpression(step.getAmountExpression())
                .payer(step.getPayer())
                .roller(step.getRoller())
                .rollType(step.getRollType())
                .trait(step.getTrait())
                .difficulty(step.getDifficulty())
                .damageDiceCount(step.getDamage() == null ? null : step.getDamage().getDiceCount())
                .damageDiceCountExpression(step.getDamageDiceCountExpression())
                .damageDiceType(step.getDamage() == null ? null : step.getDamage().getDiceType())
                .damageModifier(step.getDamage() == null ? null : step.getDamage().getModifier())
                .damageModifierExpression(step.getDamageModifierExpression())
                .damageType(step.getDamage() == null ? null : step.getDamage().getDamageType())
                .damageScale(step.getDamageScale())
                .aggregation(step.getAggregation())
                .conditionApplied(step.getConditionApplied())
                .isTemporary(step.getIsTemporary())
                .substitutesFor(step.getSubstitutesFor())
                .range(step.getRange())
                .modifierTarget(step.getModifierTarget())
                .modifierOperation(step.getModifierOperation())
                .modifierValue(step.getModifierValue())
                .modifierValueExpression(step.getModifierValueExpression())
                .modifierConditionStat(step.getModifierConditionStat())
                .modifierConditionComparator(step.getModifierConditionComparator())
                .modifierConditionValue(step.getModifierConditionValue())
                .choiceGroup(step.getChoiceGroup())
                .choiceOption(step.getChoiceOption())
                .choicePicks(step.getChoicePicks())
                .choicePicksExpression(step.getChoicePicksExpression())
                .choiceAllowRepeats(step.getChoiceAllowRepeats())
                .text(step.getText())
                .materials(materials == null ? null : materials.stream().map(this::toMaterialResponse).toList())
                .createdAt(step.getCreatedAt())
                .lastModifiedAt(step.getLastModifiedAt())
                .build();
    }

    /**
     * Converts a FeatureActionStepMaterial entity into a response DTO.
     *
     * @param material The material line entity
     * @return FeatureActionStepMaterialResponse DTO
     */
    private FeatureActionStepMaterialResponse toMaterialResponse(FeatureActionStepMaterial material) {
        return FeatureActionStepMaterialResponse.builder()
                .id(material.getId())
                .displayOrder(material.getDisplayOrder())
                .resource(material.getResource())
                .amount(material.getAmount())
                .text(material.getText())
                .createdAt(material.getCreatedAt())
                .lastModifiedAt(material.getLastModifiedAt())
                .build();
    }
}
