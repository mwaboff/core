package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * What a character has recorded for one {@link FeatureAction} on one of their cards: how many uses
 * are spent and whether it is switched on. No row means none spent and switched off.
 * <p>
 * The card is part of the key because two cards can share a feature. Rows outlive the card leaving
 * the sheet, so undoing a level-up brings them back.
 * </p>
 */
@Entity
@Table(name = "character_sheet_action_states")
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class CharacterSheetActionState extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "character_sheet_id", nullable = false)
    private CharacterSheet characterSheet;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "card_id", nullable = false)
    private Card card;

    /**
     * The action this state is for. Deleting the action deletes the state with it.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "feature_action_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FeatureAction featureAction;

    /**
     * Uses spent since the action last reset. Can exceed the action's limit if an admin lowers it.
     */
    @Column(nullable = false)
    @Builder.Default
    private Integer used = 0;

    /**
     * Whether a {@code TOGGLE} action is switched on. Only ever true while the card is in the
     * loadout.
     */
    @Column(nullable = false)
    @Builder.Default
    private Boolean active = false;
}
