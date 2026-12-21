package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.response.FeatureActionResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionStepResponse;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.UseGate;
import com.aboff.core.repository.dh.FeatureActionRepository;
import com.aboff.core.repository.dh.FeatureActionStepMaterialRepository;
import com.aboff.core.repository.dh.FeatureActionStepRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for FeatureActionService.
 * Covers resolveActions' batched-query grouping (actions -> steps -> materials), field mapping
 * from entity to response DTO, and the short-circuit behavior when a feature has no actions.
 */
@ExtendWith(MockitoExtension.class)
class FeatureActionServiceTest {

    @Mock
    private FeatureActionRepository featureActionRepository;

    @Mock
    private FeatureActionStepRepository featureActionStepRepository;

    @Mock
    private FeatureActionStepMaterialRepository featureActionStepMaterialRepository;

    @InjectMocks
    private FeatureActionService featureActionService;

    @Test
    void resolveActions_NoActions_ReturnsEmptyListWithoutQueryingSteps() {
        // Arrange
        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(1L)).thenReturn(List.of());

        // Act
        List<FeatureActionResponse> result = featureActionService.resolveActions(1L);

        // Assert
        assertThat(result).isEmpty();
        verify(featureActionStepRepository, never()).findByFeatureActionIdInOrderByDisplayOrder(anyList());
        verify(featureActionStepMaterialRepository, never()).findByStepIdInOrderByDisplayOrder(anyList());
    }

    @Test
    void resolveActions_ActionWithNoSteps_ReturnsActionWithEmptyStepsList() {
        // Arrange
        FeatureAction action = FeatureAction.builder()
                .id(1L)
                .displayOrder(0)
                .actionType(FeatureActionType.PASSIVE)
                .requiresGm(false)
                .vaultOnUse(false)
                .createdAt(LocalDateTime.now())
                .build();

        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(1L)).thenReturn(List.of(action));
        when(featureActionStepRepository.findByFeatureActionIdInOrderByDisplayOrder(List.of(1L))).thenReturn(List.of());

        // Act
        List<FeatureActionResponse> result = featureActionService.resolveActions(1L);

        // Assert
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getSteps()).isEmpty();
        verify(featureActionStepMaterialRepository, never()).findByStepIdInOrderByDisplayOrder(anyList());
    }

    @Test
    void resolveActions_MapsActionFieldsIncludingSynergyGate() {
        // Arrange
        Domain domain = Domain.builder().id(7L).build();
        FeatureAction action = FeatureAction.builder()
                .id(1L)
                .displayOrder(0)
                .label("Cast")
                .actionType(FeatureActionType.ACTIVE)
                .trigger(null)
                .resetCadence(ResetCadence.LONG_REST)
                .usesMax(2)
                .consumesUseOn(UseGate.SUCCESS)
                .requiresGm(false)
                .vaultOnUse(false)
                .synergyGateDomain(domain)
                .synergyGateMinCount(4)
                .notes("residue")
                .createdAt(LocalDateTime.now())
                .lastModifiedAt(LocalDateTime.now())
                .build();

        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(1L)).thenReturn(List.of(action));
        when(featureActionStepRepository.findByFeatureActionIdInOrderByDisplayOrder(List.of(1L))).thenReturn(List.of());

        // Act
        FeatureActionResponse result = featureActionService.resolveActions(1L).get(0);

        // Assert
        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getLabel()).isEqualTo("Cast");
        assertThat(result.getActionType()).isEqualTo(FeatureActionType.ACTIVE);
        assertThat(result.getResetCadence()).isEqualTo(ResetCadence.LONG_REST);
        assertThat(result.getUsesMax()).isEqualTo(2);
        assertThat(result.getConsumesUseOn()).isEqualTo(UseGate.SUCCESS);
        assertThat(result.getSynergyGateDomainId()).isEqualTo(7L);
        assertThat(result.getSynergyGateMinCount()).isEqualTo(4);
        assertThat(result.getNotes()).isEqualTo("residue");
    }

    @Test
    void resolveActions_GroupsStepsAndMaterialsUnderTheirOwningRows() {
        // Arrange: two actions, each with one step; only action 1's step is a CRAFT step with a
        // material line. Verifies grouping doesn't cross-contaminate between actions/steps.
        FeatureAction action1 = FeatureAction.builder()
                .id(1L).displayOrder(0).actionType(FeatureActionType.ACTIVE)
                .requiresGm(false).vaultOnUse(false).build();
        FeatureAction action2 = FeatureAction.builder()
                .id(2L).displayOrder(1).actionType(FeatureActionType.PASSIVE)
                .requiresGm(false).vaultOnUse(false).build();

        FeatureActionStep craftStep = FeatureActionStep.builder()
                .id(10L).displayOrder(0).featureAction(action1)
                .stepType(FeatureStepType.CRAFT).rendersChip(true).repeatable(false)
                .isTemporary(false).choiceAllowRepeats(true)
                .build();
        FeatureActionStep otherStep = FeatureActionStep.builder()
                .id(11L).displayOrder(0).featureAction(action2)
                .stepType(FeatureStepType.NARRATIVE).rendersChip(false).repeatable(false)
                .isTemporary(false).choiceAllowRepeats(true).text("flavor text")
                .build();

        FeatureActionStepMaterial material = FeatureActionStepMaterial.builder()
                .id(20L).displayOrder(0).step(craftStep).resource("SCRAP_MATERIAL").amount(3).text("gears")
                .build();

        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(1L))
                .thenReturn(List.of(action1, action2));
        when(featureActionStepRepository.findByFeatureActionIdInOrderByDisplayOrder(List.of(1L, 2L)))
                .thenReturn(List.of(craftStep, otherStep));
        when(featureActionStepMaterialRepository.findByStepIdInOrderByDisplayOrder(List.of(10L, 11L)))
                .thenReturn(List.of(material));

        // Act
        List<FeatureActionResponse> result = featureActionService.resolveActions(1L);

        // Assert
        assertThat(result).hasSize(2);

        FeatureActionResponse resultAction1 = result.get(0);
        assertThat(resultAction1.getSteps()).hasSize(1);
        FeatureActionStepResponse resultCraftStep = resultAction1.getSteps().get(0);
        assertThat(resultCraftStep.getStepType()).isEqualTo(FeatureStepType.CRAFT);
        assertThat(resultCraftStep.getMaterials()).hasSize(1);
        assertThat(resultCraftStep.getMaterials().get(0).getResource()).isEqualTo("SCRAP_MATERIAL");
        assertThat(resultCraftStep.getMaterials().get(0).getAmount()).isEqualTo(3);

        FeatureActionResponse resultAction2 = result.get(1);
        assertThat(resultAction2.getSteps()).hasSize(1);
        FeatureActionStepResponse resultOtherStep = resultAction2.getSteps().get(0);
        assertThat(resultOtherStep.getStepType()).isEqualTo(FeatureStepType.NARRATIVE);
        assertThat(resultOtherStep.getText()).isEqualTo("flavor text");
        // Only the CRAFT step has materials -- the narrative step's list stays null, not empty,
        // since the entity carries no rows to map.
        assertThat(resultOtherStep.getMaterials()).isNull();
    }

    @Test
    void resolveActions_MapsStepDamageFieldsFromEmbeddedDamageRoll() {
        // Arrange
        FeatureAction action = FeatureAction.builder()
                .id(1L).displayOrder(0).actionType(FeatureActionType.ACTIVE)
                .requiresGm(false).vaultOnUse(false).build();

        DamageRoll damage = DamageRoll.builder()
                .diceCount(2).diceType(DiceType.D8).modifier(3).damageType(DamageType.MAGIC)
                .build();

        FeatureActionStep damageStep = FeatureActionStep.builder()
                .id(10L).displayOrder(0).featureAction(action)
                .stepType(FeatureStepType.DAMAGE).rendersChip(true).repeatable(false)
                .roller(StepActor.SELF).damage(damage)
                .isTemporary(false).choiceAllowRepeats(true)
                .build();

        when(featureActionRepository.findByFeatureIdAndDeletedAtIsNullOrderByDisplayOrder(1L)).thenReturn(List.of(action));
        when(featureActionStepRepository.findByFeatureActionIdInOrderByDisplayOrder(List.of(1L))).thenReturn(List.of(damageStep));
        when(featureActionStepMaterialRepository.findByStepIdInOrderByDisplayOrder(List.of(10L))).thenReturn(List.of());

        // Act
        FeatureActionStepResponse result = featureActionService.resolveActions(1L).get(0).getSteps().get(0);

        // Assert
        assertThat(result.getDamageDiceCount()).isEqualTo(2);
        assertThat(result.getDamageDiceType()).isEqualTo(DiceType.D8);
        assertThat(result.getDamageModifier()).isEqualTo(3);
        assertThat(result.getDamageType()).isEqualTo(DamageType.MAGIC);
        assertThat(result.getRoller()).isEqualTo(StepActor.SELF);
    }
}
