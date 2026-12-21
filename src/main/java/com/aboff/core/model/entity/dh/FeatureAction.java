package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.BaseEntity;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * Entity representing one row of the {@code feature_actions} table: one clickable chip, or one
 * always-on passive block, belonging to a {@link Feature}.
 * <p>
 * Mirrors the {@code feature_action} object in the Feature Actions encoding contract
 * ({@code .research/feature-actions/contract/shard.schema.json}). Splitting granularity follows
 * the contract's golden set: a feature that a player presses twice (e.g. "cast" then "damage")
 * is two rows, however many steps each takes.
 * </p>
 * <p>
 * This entity models every card type the contract allows; nothing populates it in Phase 1. Use
 * limits ({@code resetCadence}/{@code usesMax}/{@code consumesUseOn}) describe the action's
 * printed definition only -- per-character use counters are a separate, later concern (D6 in the
 * contract's decision log) and are intentionally not modelled here.
 * </p>
 */
@Entity
@Table(name = "feature_actions")
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureAction extends BaseEntity {

    /**
     * The feature this action belongs to.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feature_id", nullable = false)
    private Feature feature;

    /**
     * Render order among this feature's actions, ascending, starting at 0. Sorted
     * application-side; there is no {@code @OrderColumn} on this model, matching house
     * convention.
     */
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    /**
     * Optional chip-text disambiguator, used only when two actions on the same feature would
     * otherwise derive identical button text. Absent on most actions -- chip text is normally
     * derived from the action's first chip-rendering step, not authored here.
     */
    @Column(length = 100)
    private String label;

    /**
     * What kind of action this is.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "action_type", nullable = false, length = 20)
    private FeatureActionType actionType;

    /**
     * For {@code REACTION} actions, the verbatim condition that fires it. Free prose; nothing
     * evaluates it. Null for actions the actor initiates.
     */
    @Column(columnDefinition = "TEXT")
    private String trigger;

    /**
     * When the use counter refreshes. Null means unlimited use, which is the common case.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "reset_cadence", length = 20)
    private ResetCadence resetCadence;

    /**
     * How many uses per cadence period. Null means unlimited. Mutually exclusive with
     * {@link #usesMaxExpression} -- set exactly one of the pair.
     */
    @Column(name = "uses_max")
    private Integer usesMax;

    /**
     * A verbatim expression for a use cap that is not a static integer (e.g. a token pool sized
     * from a trait). Set instead of {@link #usesMax}, never alongside it. Free text; nothing
     * evaluates it yet.
     */
    @Column(name = "uses_max_expression", columnDefinition = "TEXT")
    private String usesMaxExpression;

    /**
     * A verbatim event-based end condition for the ongoing effect this action turns on, distinct
     * from {@link #resetCadence}, which refreshes a use counter rather than ending an effect.
     * Free text that nothing can act on yet.
     */
    @Column(name = "expires_on", columnDefinition = "TEXT")
    private String expiresOn;

    /**
     * Which roll outcome burns a use of {@link #usesMax}/{@link #usesMaxExpression}. Null means
     * the use is always consumed. Bookkeeping only -- never disables or hides the chip.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "consumes_use_on", length = 10)
    private UseGate consumesUseOn;

    /**
     * True when this action has no mechanical hook the app can execute, so it is GM-adjudicated
     * at the table.
     */
    @Column(name = "requires_gm", nullable = false)
    @Builder.Default
    private Boolean requiresGm = false;

    /**
     * True when using this action removes the card from the active loadout permanently.
     * Normally pairs with {@code actionType = ONE_TIME_CHOICE} and
     * {@code resetCadence = PERMANENT}.
     */
    @Column(name = "vault_on_use", nullable = false)
    @Builder.Default
    private Boolean vaultOnUse = false;

    /**
     * The domain half of a loadout-composition precondition (e.g. "4+ Blade cards in your
     * loadout"). Null when this action carries no synergy gate. Paired with
     * {@link #synergyGateMinCount} -- set both or neither.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "synergy_gate_domain_id")
    private Domain synergyGateDomain;

    /**
     * The minimum card count half of a loadout-composition precondition. Paired with
     * {@link #synergyGateDomain} -- set both or neither.
     */
    @Column(name = "synergy_gate_min_count")
    private Integer synergyGateMinCount;

    /**
     * The un-encodable residue of this action, shown to the player as prose beneath the chip.
     * User-visible, unlike {@code Feature.description}'s encoder-facing counterpart.
     */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * Timestamp indicating when this action was soft-deleted. If null, the action is active.
     */
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    /**
     * Returns whether this action has been soft-deleted.
     *
     * @return true if the action is deleted, false otherwise
     */
    public boolean isDeleted() {
        return deletedAt != null;
    }

    /**
     * Soft deletes the action by setting the deleted_at timestamp.
     */
    public void softDelete() {
        this.deletedAt = LocalDateTime.now();
    }

    /**
     * Restores a soft-deleted action.
     */
    public void restore() {
        this.deletedAt = null;
    }
}
