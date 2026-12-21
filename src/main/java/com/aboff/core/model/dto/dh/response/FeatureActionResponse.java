package com.aboff.core.model.dto.dh.response;

import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Response DTO for one clickable chip, or one always-on passive block, belonging to a
 * {@link FeatureResponse}.
 * <p>
 * Mirrors {@link com.aboff.core.model.entity.dh.FeatureAction} field-for-field. Returned by
 * {@code FeatureActionService#resolveActions}, and surfaced on {@link FeatureResponse#getActions()}
 * only when the caller requests {@code ?expand=actions} — matching how {@code costTags} and
 * {@code modifiers} are gated on {@link FeatureResponse}.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FeatureActionResponse {

    /**
     * Unique identifier for the action.
     */
    private Long id;

    /**
     * Render order among this feature's actions, ascending, starting at 0.
     */
    private Integer displayOrder;

    /**
     * Optional chip-text disambiguator. Null on most actions.
     */
    private String label;

    /**
     * What kind of action this is.
     */
    private FeatureActionType actionType;

    /**
     * For {@code REACTION} actions, the verbatim condition that fires it. Null for actions the
     * actor initiates.
     */
    private String trigger;

    /**
     * When the use counter refreshes. Null means unlimited use.
     */
    private ResetCadence resetCadence;

    /**
     * How many uses per cadence period. Null means unlimited. Mutually exclusive with
     * {@link #usesMaxExpression}.
     */
    private Integer usesMax;

    /**
     * A verbatim expression for a use cap that is not a static integer. Set instead of
     * {@link #usesMax}.
     */
    private String usesMaxExpression;

    /**
     * A verbatim event-based end condition for the ongoing effect this action turns on.
     */
    private String expiresOn;

    /**
     * Which roll outcome burns a use of {@link #usesMax}/{@link #usesMaxExpression}. Null means
     * the use is always consumed.
     */
    private UseGate consumesUseOn;

    /**
     * True when this action has no mechanical hook the app can execute, so it is
     * GM-adjudicated at the table.
     */
    private Boolean requiresGm;

    /**
     * True when using this action removes the card from the active loadout permanently.
     */
    private Boolean vaultOnUse;

    /**
     * The domain half of a loadout-composition precondition. Null when this action carries no
     * synergy gate. Paired with {@link #synergyGateMinCount}.
     */
    private Long synergyGateDomainId;

    /**
     * The minimum card count half of a loadout-composition precondition. Paired with
     * {@link #synergyGateDomainId}.
     */
    private Integer synergyGateMinCount;

    /**
     * The un-encodable residue of this action, shown to the player as prose beneath the chip.
     */
    private String notes;

    /**
     * Timestamp when the action was created.
     */
    private LocalDateTime createdAt;

    /**
     * Timestamp when the action was last modified.
     */
    private LocalDateTime lastModifiedAt;

    /**
     * Timestamp when the action was soft-deleted (null if not deleted).
     */
    private LocalDateTime deletedAt;

    /**
     * This action's ordered steps. Always included in full — there is no separate expand for
     * it, since an action's steps are what make the action mean anything; see the class javadoc.
     */
    private List<FeatureActionStepResponse> steps;
}
