package com.aboff.core.model.dto.dh.response;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One action of a feature: a clickable chip, or an always-on passive block.
 * <p>
 * An admin can send it back as a {@code FeatureActionInput}. {@link #trigger}, {@link #expiresOn}
 * and {@link #notes} are for admins only and are left out of every other response, as is each
 * step's {@code text}. See {@code FeatureAction} for what each field means.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FeatureActionResponse {

    private Long id;

    private FeatureActionType actionType;

    private String label;

    /** Admin responses only. */
    private String trigger;

    private ResetCadence resetCadence;

    private Integer usesMax;

    private String usesMaxExpression;

    private UseGate consumesUseOn;

    /** Admin responses only. */
    private String expiresOn;

    private ResetCadence endsOn;

    private Boolean requiresGm;

    private Boolean vaultOnUse;

    private SynergyGate synergyGate;

    /** Admin responses only. */
    private String notes;

    /** The action's steps, in order. */
    private List<FeatureActionStepResponse> steps;

    /**
     * How many cards of a domain the loadout must hold for the action to be usable.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SynergyGate {
        private Long domainId;
        private String domain;
        private Integer minCount;
    }
}
