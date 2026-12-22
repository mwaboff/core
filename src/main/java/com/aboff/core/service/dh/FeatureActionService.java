package com.aboff.core.service.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.UpdateFeatureActionsRequest;
import com.aboff.core.model.dto.dh.response.FeatureActionResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionStepResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionsResponse;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.service.AuditLogger;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Reads and edits a feature's actions and converts them to responses. Storing them is
 * {@link FeatureActionWriter}'s job.
 */
@Service
@RequiredArgsConstructor
public class FeatureActionService {

    private final FeatureRepository featureRepository;
    private final FeatureActionWriter featureActionWriter;
    private final AuditLogger auditLogger;

    /**
     * Retrieves a feature's actions for an admin.
     *
     * @param featureId the feature ID
     * @return its actions, in display order, with every field
     * @throws EntityNotFoundException if the feature is not found or is deleted
     */
    @Transactional(readOnly = true)
    public FeatureActionsResponse getActions(Long featureId) {
        return new FeatureActionsResponse(toAdminResponses(findFeature(featureId)));
    }

    /**
     * Replaces a feature's actions; see {@link FeatureActionWriter#replaceActions}.
     *
     * @param featureId      the feature ID
     * @param request        the feature's complete list of actions
     * @param authentication the authentication of the requesting user
     * @return the actions as saved, with every field
     * @throws EntityNotFoundException if the feature is not found or is deleted
     * @throws IllegalStateException   if the writer rejects the actions
     */
    @Transactional
    public FeatureActionsResponse updateActions(
            Long featureId, UpdateFeatureActionsRequest request, Authentication authentication) {
        Feature feature = findFeature(featureId);
        featureActionWriter.replaceActions(feature, request.getActions());
        auditLogger.log(AuditAction.CONTENT_UPDATED, AuditContext.forUser(authentication).withEntityType("feature").build(),
                "actions of feature_id: " + featureId);
        return new FeatureActionsResponse(toAdminResponses(feature));
    }

    private Feature findFeature(Long featureId) {
        return featureRepository.findByIdAndDeletedAtIsNull(featureId)
                .orElseThrow(() -> new EntityNotFoundException("Feature not found with id: " + featureId));
    }

    /**
     * Converts a feature's actions for any signed-in user, leaving out the fields that are for
     * admins only.
     *
     * @param feature the feature
     * @return its actions, in display order
     */
    public List<FeatureActionResponse> toResponses(Feature feature) {
        return feature.getActions().stream().map(action -> toResponse(action, false)).toList();
    }

    /**
     * Converts a feature's actions for an admin, with every field.
     *
     * @param feature the feature
     * @return its actions, in display order
     */
    public List<FeatureActionResponse> toAdminResponses(Feature feature) {
        return feature.getActions().stream().map(action -> toResponse(action, true)).toList();
    }

    private FeatureActionResponse toResponse(FeatureAction action, boolean admin) {
        return FeatureActionResponse.builder()
                .id(action.getId())
                .actionType(action.getActionType())
                .label(action.getLabel())
                .trigger(admin ? action.getTrigger() : null)
                .resetCadence(action.getResetCadence())
                .usesMax(action.getUsesMax())
                .usesMaxExpression(action.getUsesMaxExpression())
                .consumesUseOn(action.getConsumesUseOn())
                .expiresOn(admin ? action.getExpiresOn() : null)
                .endsOn(action.getEndsOn())
                .requiresGm(action.getRequiresGm())
                .vaultOnUse(action.getVaultOnUse())
                .synergyGate(action.getSynergyGateDomain() == null ? null
                        : FeatureActionResponse.SynergyGate.builder()
                                .domainId(action.getSynergyGateDomain().getId())
                                .domain(action.getSynergyGateDomain().getName())
                                .minCount(action.getSynergyGateMinCount())
                                .build())
                .notes(admin ? action.getNotes() : null)
                .steps(action.getSteps().stream().map(step -> toStepResponse(step, admin)).toList())
                .build();
    }

    private FeatureActionStepResponse toStepResponse(FeatureActionStep step, boolean admin) {
        return FeatureActionStepResponse.builder()
                .id(step.getId())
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
                .damage(toDamageResponse(step))
                .damageScale(step.getDamageScale())
                .aggregation(step.getAggregation())
                .conditionApplied(step.getConditionApplied())
                .isTemporary(step.getIsTemporary())
                .substitutesFor(step.getSubstitutesFor())
                .range(step.getRange())
                .modifier(toModifierResponse(step))
                .choiceGroup(step.getChoiceGroup())
                .choiceOption(step.getChoiceOption())
                .choicePicks(step.getChoicePicks())
                .choicePicksExpression(step.getChoicePicksExpression())
                .choiceAllowRepeats(step.getChoiceAllowRepeats())
                .text(admin ? step.getText() : null)
                .materials(step.getMaterials().isEmpty() ? null
                        : step.getMaterials().stream().map(this::toMaterialResponse).toList())
                .build();
    }

    private FeatureActionStepResponse.Damage toDamageResponse(FeatureActionStep step) {
        DamageRoll damage = step.getDamage();
        if (damage == null) {
            return null;
        }
        return FeatureActionStepResponse.Damage.builder()
                .diceCount(damage.getDiceCount())
                .diceCountExpression(step.getDamageDiceCountExpression())
                .diceType(damage.getDiceType())
                .modifier(damage.getModifier())
                .modifierExpression(step.getDamageModifierExpression())
                .damageType(damage.getDamageType())
                .build();
    }

    private FeatureActionStepResponse.Modifier toModifierResponse(FeatureActionStep step) {
        if (step.getModifierTarget() == null) {
            return null;
        }
        return FeatureActionStepResponse.Modifier.builder()
                .target(step.getModifierTarget())
                .operation(step.getModifierOperation())
                .value(step.getModifierValue())
                .valueSource(step.getModifierValueSource())
                .condition(step.getModifierConditionStat() == null ? null
                        : FeatureActionStepResponse.Condition.builder()
                                .stat(step.getModifierConditionStat())
                                .comparator(step.getModifierConditionComparator())
                                .value(step.getModifierConditionValue())
                                .build())
                .build();
    }

    private FeatureActionStepResponse.Material toMaterialResponse(FeatureActionStepMaterial material) {
        return FeatureActionStepResponse.Material.builder()
                .resource(material.getResource())
                .amount(material.getAmount())
                .text(material.getText())
                .build();
    }
}
