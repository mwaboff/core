package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import com.aboff.core.util.BlankToNull;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;

/**
 * One action of a feature, as sent by an admin edit or by the import. Its place in the list it
 * is sent in is its display order. See {@code FeatureAction} for what each field means. Blank text
 * counts as missing.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionInput {

    /**
     * The existing action this replaces, which keeps its ID. Null adds a new action. The import
     * ignores a sent value and works this out itself.
     */
    private Long id;

    @NotNull(message = "actionType is required")
    private FeatureActionType actionType;

    @Size(max = 100, message = "label must be at most 100 characters")
    @JsonDeserialize(converter = BlankToNull.class)
    private String label;

    @JsonDeserialize(converter = BlankToNull.class)
    private String trigger;

    private ResetCadence resetCadence;

    @Positive(message = "usesMax must be at least 1")
    private Integer usesMax;

    @JsonDeserialize(converter = BlankToNull.class)
    private String usesMaxExpression;

    private UseGate consumesUseOn;

    @JsonDeserialize(converter = BlankToNull.class)
    private String expiresOn;

    private ResetCadence endsOn;

    private Boolean requiresGm;

    private Boolean vaultOnUse;

    @Valid
    private SynergyGate synergyGate;

    @JsonDeserialize(converter = BlankToNull.class)
    private String notes;

    @NotEmpty(message = "an action needs at least one step")
    @Valid
    private List<@NotNull(message = "must not be null") FeatureActionStepInput> steps;

    /**
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "usesMax and usesMaxExpression are mutually exclusive")
    public boolean isUsesMaxExclusive() {
        return usesMax == null || usesMaxExpression == null;
    }

    /**
     * @return false if a use limit has no cadence to refresh it, or a cadence has no limit.
     *         {@code PERMANENT} is the cadence of a use that never comes back.
     */
    @AssertTrue(message = "a use limit and a resetCadence must be sent together")
    public boolean isResetCadenceCapped() {
        return (resetCadence != null) == (usesMax != null || usesMaxExpression != null);
    }

    /**
     * @return false if {@code consumesUseOn} is set without a use limit
     */
    @AssertTrue(message = "consumesUseOn requires usesMax or usesMaxExpression")
    public boolean isConsumesUseOnCapped() {
        return consumesUseOn == null || usesMax != null || usesMaxExpression != null;
    }

    /**
     * @return false if {@code endsOn} is a cadence that cannot end an effect
     */
    @AssertTrue(message = "endsOn must be ANY_REST, LONG_REST or SESSION")
    public boolean isEndsOnAllowed() {
        return endsOn == null || endsOn == ResetCadence.ANY_REST
                || endsOn == ResetCadence.LONG_REST || endsOn == ResetCadence.SESSION;
    }

    /**
     * How many cards of a domain the loadout must hold for the action to be usable.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SynergyGate {

        /** The domain's name, in any case. */
        @NotBlank(message = "synergyGate.domain is required")
        private String domain;

        @NotNull(message = "synergyGate.minCount is required")
        @Positive(message = "synergyGate.minCount must be at least 1")
        private Integer minCount;
    }
}
