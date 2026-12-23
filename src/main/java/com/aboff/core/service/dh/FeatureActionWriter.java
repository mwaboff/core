package com.aboff.core.service.dh;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.dto.dh.request.FeatureActionInput;
import com.aboff.core.model.dto.dh.request.FeatureActionStepInput;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.repository.dh.DomainRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Writes a feature's actions. The only place that does, so an admin edit and an import follow
 * the same rules.
 */
@Component
@RequiredArgsConstructor
public class FeatureActionWriter {

    private final DomainRepository domainRepository;
    private final EntityManager entityManager;

    /**
     * Replaces a feature's actions with the given list, in its order. An input with an ID
     * updates that action, one without adds an action, and existing actions no input names are
     * deleted. Steps are always replaced and get new IDs.
     * <p>
     * Locks the feature, so that two writes at the same moment take turns. The lock is only of
     * use if the second one then reads what the first one wrote, so a caller must not have read
     * {@code feature.getActions()} without already holding the lock.
     * </p>
     *
     * @param feature the feature, loaded in the current transaction
     * @param inputs  the feature's complete list of actions, already bean-validated
     * @throws IllegalStateException if {@link #requireWritable} rejects them
     */
    @Transactional
    public void replaceActions(Feature feature, List<FeatureActionInput> inputs) {
        entityManager.lock(feature, LockModeType.PESSIMISTIC_WRITE);
        requireWritable(feature, inputs);

        Map<Long, FeatureAction> existing = feature.getActions().stream()
                .collect(Collectors.toMap(FeatureAction::getId, Function.identity()));
        List<FeatureAction> actions = new ArrayList<>();
        for (FeatureActionInput input : inputs) {
            FeatureAction action = input.getId() == null
                    ? FeatureAction.builder().feature(feature).build()
                    : existing.get(input.getId());
            apply(input, action, actions.size());
            actions.add(action);
        }

        feature.getActions().clear();
        feature.getActions().addAll(actions);
        // Gives new actions and steps their IDs, so the caller can return them.
        entityManager.flush();
    }

    /**
     * Checks what bean validation cannot: that the feature may have actions, that every ID is
     * one of its own and used once, and that every synergy gate names a domain.
     *
     * @param feature the feature the actions are for
     * @param inputs  the feature's complete list of actions
     * @throws InvalidFieldException if a synergy gate does not name exactly one domain
     * @throws IllegalStateException if any other check fails; the API reports both as a 400
     */
    public void requireWritable(Feature feature, List<FeatureActionInput> inputs) {
        if (feature.getFeatureType() != FeatureType.DOMAIN) {
            throw new IllegalStateException("Only a DOMAIN feature can have actions; feature "
                    + feature.getId() + " is " + feature.getFeatureType());
        }

        Set<Long> unusedIds = feature.getActions().stream()
                .map(FeatureAction::getId)
                .collect(Collectors.toCollection(HashSet::new));
        for (int i = 0; i < inputs.size(); i++) {
            FeatureActionInput input = inputs.get(i);
            if (input.getId() != null && !unusedIds.remove(input.getId())) {
                throw new IllegalStateException("Action " + input.getId()
                        + " is not on feature " + feature.getId() + ", or is listed twice");
            }
            if (input.getSynergyGate() != null) {
                findDomain(input.getSynergyGate(), i);
            }
        }
    }

    private Domain findDomain(FeatureActionInput.SynergyGate gate, int actionIndex) {
        List<Domain> matches = domainRepository.findByNameIgnoreCaseAndDeletedAtIsNull(gate.getDomain());
        if (matches.size() == 1) {
            return matches.get(0);
        }
        for (Domain domain : matches) {
            if (domain.getName().equals(gate.getDomain())) {
                return domain;
            }
        }
        String problem = matches.isEmpty()
                ? "is not a known domain" : "matches more than one domain; use the exact name";
        throw new InvalidFieldException("actions[" + actionIndex + "].synergyGate.domain",
                "synergyGate.domain '" + gate.getDomain() + "' " + problem);
    }

    private void apply(FeatureActionInput input, FeatureAction action, int displayOrder) {
        FeatureActionInput.SynergyGate gate = input.getSynergyGate();
        Domain gateDomain = gate == null ? null : findDomain(gate, displayOrder);

        action.setDisplayOrder(displayOrder);
        action.setLabel(input.getLabel());
        action.setActionType(input.getActionType());
        action.setTrigger(input.getTrigger());
        action.setResetCadence(input.getResetCadence());
        action.setUsesMax(input.getUsesMax());
        action.setUsesMaxExpression(input.getUsesMaxExpression());
        action.setExpiresOn(input.getExpiresOn());
        action.setEndsOn(input.getEndsOn());
        action.setConsumesUseOn(input.getConsumesUseOn());
        action.setRequiresGm(Boolean.TRUE.equals(input.getRequiresGm()));
        action.setVaultOnUse(Boolean.TRUE.equals(input.getVaultOnUse()));
        action.setSynergyGateDomain(gateDomain);
        action.setSynergyGateMinCount(gate == null ? null : gate.getMinCount());
        action.setNotes(input.getNotes());

        action.getSteps().clear();
        for (FeatureActionStepInput step : input.getSteps()) {
            action.getSteps().add(toStep(step, action, action.getSteps().size()));
        }
    }

    private FeatureActionStep toStep(FeatureActionStepInput input, FeatureAction action, int displayOrder) {
        FeatureActionStep step = FeatureActionStep.builder()
                .featureAction(action)
                .displayOrder(displayOrder)
                .stepType(input.getStepType())
                .rendersChip(input.getRendersChip())
                .repeatable(Boolean.TRUE.equals(input.getRepeatable()))
                .resource(input.getResource())
                .amount(input.getAmount())
                .amountExpression(input.getAmountExpression())
                .payer(input.getPayer())
                .roller(input.getRoller())
                .rollType(input.getRollType())
                .trait(input.getTrait())
                .difficulty(input.getDifficulty())
                .damageScale(input.getDamageScale())
                .aggregation(input.getAggregation())
                .conditionApplied(input.getConditionApplied())
                .isTemporary(Boolean.TRUE.equals(input.getIsTemporary()))
                .substitutesFor(input.getSubstitutesFor())
                .range(input.getRange())
                .choiceGroup(input.getChoiceGroup())
                .choiceOption(input.getChoiceOption())
                .choicePicks(input.getChoicePicks())
                .choicePicksExpression(input.getChoicePicksExpression())
                .choiceAllowRepeats(!Boolean.FALSE.equals(input.getChoiceAllowRepeats()))
                .text(input.getText())
                .build();

        FeatureActionStepInput.Damage damage = input.getDamage();
        if (damage != null) {
            step.setDamage(DamageRoll.builder()
                    .diceCount(damage.getDiceCount())
                    .diceType(damage.getDiceType())
                    .modifier(damage.getModifier())
                    .damageType(damage.getDamageType())
                    .build());
            step.setDamageDiceCountExpression(damage.getDiceCountExpression());
            step.setDamageModifierExpression(damage.getModifierExpression());
        }

        FeatureActionStepInput.Modifier modifier = input.getModifier();
        if (modifier != null) {
            step.setModifierTarget(modifier.getTarget());
            step.setModifierOperation(modifier.getOperation());
            step.setModifierValue(modifier.getValue());
            step.setModifierValueSource(modifier.getValueSource());

            FeatureActionStepInput.Condition condition = modifier.getCondition();
            if (condition != null) {
                step.setModifierConditionStat(condition.getStat());
                step.setModifierConditionComparator(condition.getComparator());
                step.setModifierConditionValue(condition.getValue());
            }
        }

        if (input.getMaterials() != null) {
            for (FeatureActionStepInput.Material material : input.getMaterials()) {
                step.getMaterials().add(FeatureActionStepMaterial.builder()
                        .step(step)
                        .displayOrder(step.getMaterials().size())
                        .resource(material.getResource())
                        .amount(material.getAmount())
                        .text(material.getText())
                        .build());
            }
        }
        return step;
    }
}
