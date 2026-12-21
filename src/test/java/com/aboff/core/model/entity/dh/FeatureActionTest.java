package com.aboff.core.model.entity.dh;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the FeatureAction entity.
 */
class FeatureActionTest {

    @Test
    void builder_WithAllFields_CreatesValidInstance() {
        Feature feature = Feature.builder().id(1L).name("Cast Fireball").build();
        Domain domain = Domain.builder().id(1L).name("Blade").build();

        FeatureAction action = FeatureAction.builder()
                .feature(feature)
                .displayOrder(0)
                .label("Kill")
                .actionType(FeatureActionType.ACTIVE)
                .trigger("When you take damage")
                .resetCadence(ResetCadence.LONG_REST)
                .usesMax(1)
                .expiresOn("until the next long rest")
                .consumesUseOn(UseGate.SUCCESS)
                .requiresGm(true)
                .vaultOnUse(true)
                .synergyGateDomain(domain)
                .synergyGateMinCount(4)
                .notes("Encoder residue")
                .build();

        assertThat(action.getFeature()).isEqualTo(feature);
        assertThat(action.getDisplayOrder()).isZero();
        assertThat(action.getLabel()).isEqualTo("Kill");
        assertThat(action.getActionType()).isEqualTo(FeatureActionType.ACTIVE);
        assertThat(action.getTrigger()).isEqualTo("When you take damage");
        assertThat(action.getResetCadence()).isEqualTo(ResetCadence.LONG_REST);
        assertThat(action.getUsesMax()).isEqualTo(1);
        assertThat(action.getExpiresOn()).isEqualTo("until the next long rest");
        assertThat(action.getConsumesUseOn()).isEqualTo(UseGate.SUCCESS);
        assertThat(action.getRequiresGm()).isTrue();
        assertThat(action.getVaultOnUse()).isTrue();
        assertThat(action.getSynergyGateDomain()).isEqualTo(domain);
        assertThat(action.getSynergyGateMinCount()).isEqualTo(4);
        assertThat(action.getNotes()).isEqualTo("Encoder residue");
    }

    @Test
    void builder_WithMinimalFields_UsesDefaults() {
        Feature feature = Feature.builder().id(1L).name("Untouchable").build();

        FeatureAction action = FeatureAction.builder()
                .feature(feature)
                .displayOrder(0)
                .actionType(FeatureActionType.PASSIVE)
                .build();

        assertThat(action.getLabel()).isNull();
        assertThat(action.getUsesMax()).isNull();
        assertThat(action.getUsesMaxExpression()).isNull();
        assertThat(action.getResetCadence()).isNull();
        assertThat(action.getConsumesUseOn()).isNull();
        assertThat(action.getSynergyGateDomain()).isNull();
        assertThat(action.getSynergyGateMinCount()).isNull();
        assertThat(action.getRequiresGm()).isFalse();
        assertThat(action.getVaultOnUse()).isFalse();
    }

    @Test
    void usesMaxExpression_MutuallyExclusiveWithUsesMax_BothCanBeSetIndependently() {
        FeatureAction expressionBased = FeatureAction.builder()
                .actionType(FeatureActionType.ACTIVE)
                .displayOrder(0)
                .usesMaxExpression("equal to your Spellcast trait")
                .build();

        assertThat(expressionBased.getUsesMax()).isNull();
        assertThat(expressionBased.getUsesMaxExpression()).isEqualTo("equal to your Spellcast trait");
    }

    @Test
    void isDeleted_WhenDeletedAtIsNull_ReturnsFalse() {
        FeatureAction action = FeatureAction.builder().displayOrder(0).deletedAt(null).build();
        assertThat(action.isDeleted()).isFalse();
    }

    @Test
    void softDeleteThenRestore_TogglesDeletedState() {
        FeatureAction action = FeatureAction.builder().displayOrder(0).build();

        assertThat(action.isDeleted()).isFalse();

        action.softDelete();
        assertThat(action.isDeleted()).isTrue();
        assertThat(action.getDeletedAt()).isNotNull();

        action.restore();
        assertThat(action.isDeleted()).isFalse();
        assertThat(action.getDeletedAt()).isNull();
    }

    @Test
    void equals_SameId_ReturnsTrue() {
        FeatureAction a = FeatureAction.builder().id(1L).displayOrder(0).build();
        FeatureAction b = FeatureAction.builder().id(1L).displayOrder(1).build();

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
    }

    @Test
    void equals_DifferentId_ReturnsFalse() {
        FeatureAction a = FeatureAction.builder().id(1L).displayOrder(0).build();
        FeatureAction b = FeatureAction.builder().id(2L).displayOrder(0).build();

        assertThat(a).isNotEqualTo(b);
    }

    @Test
    void setters_UpdateValues() {
        FeatureAction action = FeatureAction.builder().displayOrder(0).build();

        LocalDateTime deletedAt = LocalDateTime.now();
        action.setNotes("updated");
        action.setDeletedAt(deletedAt);

        assertThat(action.getNotes()).isEqualTo("updated");
        assertThat(action.getDeletedAt()).isEqualTo(deletedAt);
    }
}
