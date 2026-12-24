package com.aboff.core.model.entity.dh;

import com.aboff.core.model.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * A condition on one adversary in a fight: either a {@link Condition} from the catalogue or a name
 * the GM typed, never both.
 * <p>
 * Kept apart from {@link CharacterSheetCondition}, which always refers to the catalogue and counts
 * stacks.
 * </p>
 */
@Entity
@Table(name = "encounter_run_adversary_conditions")
@Data
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
public class EncounterRunAdversaryCondition extends BaseEntity {

    /**
     * The adversary in the fight. Taking it out of the fight deletes its conditions.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "encounter_run_adversary_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private EncounterRunAdversary encounterRunAdversary;

    /**
     * The catalogue condition, or null when {@link #name} is set.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "condition_id")
    private Condition condition;

    /**
     * The name the GM typed, or null when {@link #condition} is set.
     */
    @Column(name = "name", length = 100)
    private String name;

    /**
     * Returns the name to show, wherever it comes from.
     *
     * @return the catalogue condition's name, or the one the GM typed
     */
    public String displayName() {
        return condition != null ? condition.getName() : name;
    }
}
