package com.aboff.core.model.entity.dh;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for FeatureAction and its steps.
 */
class FeatureActionTest {

    @Test
    void actionBuilder_WithMinimalFields_UsesDefaults() {
        FeatureAction action = FeatureAction.builder().actionType(FeatureActionType.PASSIVE).build();

        assertThat(action.getRequiresGm()).isFalse();
        assertThat(action.getVaultOnUse()).isFalse();
        assertThat(action.getSteps()).isEmpty();
    }

    @Test
    void stepBuilder_WithMinimalFields_UsesDefaults() {
        FeatureActionStep step = FeatureActionStep.builder().stepType(FeatureStepType.NARRATIVE).build();

        assertThat(step.getRepeatable()).isFalse();
        assertThat(step.getIsTemporary()).isFalse();
        assertThat(step.getChoiceAllowRepeats()).isTrue();
        assertThat(step.getMaterials()).isEmpty();
    }

    @Test
    void toString_OnLinkedEntities_DoesNotRecurse() {
        Feature feature = Feature.builder().id(1L).name("Example").build();
        FeatureAction action = FeatureAction.builder().id(2L).feature(feature).build();
        FeatureActionStep step = FeatureActionStep.builder().id(3L).featureAction(action).build();
        step.setMaterials(List.of(FeatureActionStepMaterial.builder().id(4L).step(step).build()));
        action.setSteps(List.of(step));
        feature.setActions(List.of(action));

        assertThat(feature.toString()).contains("Example");
        assertThat(step.getMaterials().get(0).toString()).contains("Example");
    }
}
