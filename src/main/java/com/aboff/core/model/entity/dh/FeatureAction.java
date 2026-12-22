package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.BaseEntity;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.UseGate;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.BatchSize;

import java.util.ArrayList;
import java.util.List;

/**
 * Entity representing one row of the {@code feature_actions} table: one clickable chip, or one
 * always-on passive block, belonging to a {@link Feature}.
 * <p>
 * A feature that a player presses twice (e.g. "cast" then "damage") is two rows, however many
 * steps each takes. Use limits ({@code resetCadence}/{@code usesMax}/{@code consumesUseOn})
 * describe the action itself, not how many uses any character has spent.
 * </p>
 * <p>
 * Rows are written only by {@code FeatureActionWriter}. An action that is removed is deleted
 * outright, along with its steps.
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
     * Render order among this feature's actions, ascending, starting at 0.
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
     * For {@code REACTION} actions, the condition that fires it. Free prose; nothing evaluates
     * it. For admins only.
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
     * {@link #usesMaxExpression}.
     */
    @Column(name = "uses_max")
    private Integer usesMax;

    /**
     * A use cap that is not a static integer. Set instead of {@link #usesMax}, never alongside
     * it. Free text; nothing evaluates it.
     */
    @Column(name = "uses_max_expression", columnDefinition = "TEXT")
    private String usesMaxExpression;

    /**
     * What ends the ongoing effect this action turns on, distinct from {@link #resetCadence},
     * which refreshes a use counter rather than ending an effect. Free text; nothing evaluates
     * it. For admins only.
     */
    @Column(name = "expires_on", columnDefinition = "TEXT")
    private String expiresOn;

    /**
     * Which rest, or the start of a new session, switches this action's effect off and clears
     * the tokens it placed. Null when none of them does. Only {@code ANY_REST},
     * {@code LONG_REST} and {@code SESSION} are allowed.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "ends_on", length = 20)
    private ResetCadence endsOn;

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
     * The domain half of a loadout-composition precondition: the action needs at least
     * {@link #synergyGateMinCount} cards of this domain in the loadout. Null when this action
     * carries no synergy gate. Set both or neither.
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
     * What the structured fields cannot express about this action. For admins only.
     */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * What this action does, in order.
     */
    @OneToMany(mappedBy = "featureAction", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("displayOrder")
    @BatchSize(size = 100)
    @Builder.Default
    @ToString.Exclude
    private List<FeatureActionStep> steps = new ArrayList<>();
}
