package com.aboff.core.model.entity.dh;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the FeatureActionStepMaterial entity.
 */
class FeatureActionStepMaterialTest {

    @Test
    void builder_WithAllFields_CreatesValidInstance() {
        FeatureActionStep step = FeatureActionStep.builder().id(1L).displayOrder(0).build();

        FeatureActionStepMaterial material = FeatureActionStepMaterial.builder()
                .step(step)
                .displayOrder(0)
                .resource("SCRAP_MATERIAL")
                .amount(3)
                .text("gears")
                .build();

        assertThat(material.getStep()).isEqualTo(step);
        assertThat(material.getDisplayOrder()).isZero();
        assertThat(material.getResource()).isEqualTo("SCRAP_MATERIAL");
        assertThat(material.getAmount()).isEqualTo(3);
        assertThat(material.getText()).isEqualTo("gears");
    }

    @Test
    void equals_SameId_ReturnsTrue() {
        FeatureActionStepMaterial a = FeatureActionStepMaterial.builder().id(1L).amount(1).build();
        FeatureActionStepMaterial b = FeatureActionStepMaterial.builder().id(1L).amount(2).build();

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
    }

    @Test
    void setters_UpdateValues() {
        FeatureActionStepMaterial material = FeatureActionStepMaterial.builder().amount(1).build();

        material.setAmount(4);
        material.setText("aluminum");

        assertThat(material.getAmount()).isEqualTo(4);
        assertThat(material.getText()).isEqualTo("aluminum");
    }
}
