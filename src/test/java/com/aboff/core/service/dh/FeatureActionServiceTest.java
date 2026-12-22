package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.FeatureActionInput;
import com.aboff.core.model.dto.dh.request.UpdateFeatureActionsRequest;
import com.aboff.core.model.dto.dh.response.FeatureActionResponse;
import com.aboff.core.model.dto.dh.response.FeatureActionStepResponse;
import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.ModifierValueSource;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.repository.dh.FeatureRepository;
import com.aboff.core.service.AuditLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for FeatureActionService: the public form of an action leaves out the admin-only
 * fields, and the admin form does not. {@code FeatureActionWriterIntegrationTest} covers every
 * field, and {@code FeatureActionControllerIntegrationTest} covers editing.
 */
@ExtendWith(MockitoExtension.class)
class FeatureActionServiceTest {

    @Mock
    private FeatureRepository featureRepository;

    @Mock
    private FeatureActionWriter featureActionWriter;

    @Mock
    private AuditLogger auditLogger;

    @InjectMocks
    private FeatureActionService service;

    private final Feature feature = Feature.builder().id(1L).actions(List.of(
            FeatureAction.builder()
                    .id(41L)
                    .actionType(FeatureActionType.REACTION)
                    .label("Example")
                    .trigger("Example trigger.")
                    .resetCadence(ResetCadence.LONG_REST)
                    .usesMax(1)
                    .expiresOn("Example ending.")
                    .endsOn(ResetCadence.ANY_REST)
                    .notes("Example notes.")
                    .synergyGateDomain(Domain.builder().id(2L).name("Example Domain").build())
                    .synergyGateMinCount(4)
                    .steps(List.of(
                            FeatureActionStep.builder()
                                    .id(90L).stepType(FeatureStepType.DAMAGE).rendersChip(true)
                                    .roller(StepActor.SELF)
                                    .damage(DamageRoll.builder()
                                            .diceCount(2).diceType(DiceType.D8).modifier(3)
                                            .damageType(DamageType.MAGIC).build())
                                    .text("Example step text.")
                                    .build(),
                            FeatureActionStep.builder()
                                    .id(91L).stepType(FeatureStepType.MODIFY_STAT).rendersChip(false)
                                    .modifierTarget(ModifierTarget.EVASION)
                                    .modifierOperation(ModifierOperation.ADD)
                                    .modifierValueSource(ModifierValueSource.HALF_AGILITY)
                                    .build()))
                    .build())).build();

    @Test
    void toResponses_LeavesOutAdminFields() {
        FeatureActionResponse action = service.toResponses(feature).get(0);

        assertThat(action.getTrigger()).isNull();
        assertThat(action.getExpiresOn()).isNull();
        assertThat(action.getNotes()).isNull();
        assertThat(action.getSteps()).allSatisfy(step -> assertThat(step.getText()).isNull());
        assertThat(action.getId()).isEqualTo(41L);
        assertThat(action.getLabel()).isEqualTo("Example");
        assertThat(action.getUsesMax()).isEqualTo(1);
        assertThat(action.getEndsOn()).isEqualTo(ResetCadence.ANY_REST);
    }

    @Test
    void toAdminResponses_DiffersOnlyInTheAdminFields() {
        FeatureActionResponse action = service.toAdminResponses(feature).get(0);

        assertThat(action.getTrigger()).isEqualTo("Example trigger.");
        assertThat(action.getExpiresOn()).isEqualTo("Example ending.");
        assertThat(action.getNotes()).isEqualTo("Example notes.");
        assertThat(action.getSteps().get(0).getText()).isEqualTo("Example step text.");

        action.setTrigger(null);
        action.setExpiresOn(null);
        action.setNotes(null);
        action.getSteps().forEach(step -> step.setText(null));
        assertThat(List.of(action)).isEqualTo(service.toResponses(feature));
    }

    @Test
    void toResponses_NestsTheGateDamageAndModifier() {
        FeatureActionResponse action = service.toResponses(feature).get(0);

        assertThat(action.getSynergyGate()).isEqualTo(new FeatureActionResponse.SynergyGate(2L, "Example Domain", 4));
        FeatureActionStepResponse damage = action.getSteps().get(0);
        assertThat(damage.getDamage()).isEqualTo(new FeatureActionStepResponse.Damage(
                2, null, DiceType.D8, 3, null, DamageType.MAGIC));
        assertThat(damage.getModifier()).isNull();
        assertThat(damage.getMaterials()).isNull();
        FeatureActionStepResponse modifyStat = action.getSteps().get(1);
        assertThat(modifyStat.getModifier()).isEqualTo(new FeatureActionStepResponse.Modifier(
                ModifierTarget.EVASION, ModifierOperation.ADD, null, ModifierValueSource.HALF_AGILITY, null));
        assertThat(modifyStat.getDamage()).isNull();
    }

    @Test
    void toResponses_FeatureWithoutActions_ReturnsEmptyList() {
        assertThat(service.toResponses(Feature.builder().id(1L).build())).isEmpty();
    }

    @Test
    void updateActions_WritesLogsAndReturnsTheAdminForm() {
        List<FeatureActionInput> inputs = List.of();
        when(featureRepository.findByIdAndDeletedAtIsNull(1L)).thenReturn(Optional.of(feature));

        assertThat(service.updateActions(1L, new UpdateFeatureActionsRequest(inputs), null).getActions())
                .isEqualTo(service.toAdminResponses(feature));

        verify(featureActionWriter).replaceActions(feature, inputs);
        verify(auditLogger).log(eq(AuditAction.CONTENT_UPDATED), any(), eq("actions of feature_id: 1"));
    }
}
