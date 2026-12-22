package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The embedded dice payload for a DAMAGE step, or a ROLL step with {@code roll_type = FLAT}.
 * Mirrors the {@code damage} object in {@code shard.schema.json}, which in turn mirrors the
 * existing {@code DamageRoll} embeddable.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardDamage {

    /** Null means the actor's Proficiency supplies the count -- a positive claim, not an absence. */
    private Integer diceCount;

    private String diceCountExpression;

    @NotNull(message = "damage.dice_type is required")
    private DiceType diceType;

    private Integer modifier;

    private String modifierExpression;

    private DamageType damageType;

    /**
     * Mirrors the table's CHECK constraint, so a dry run rejects what the write would.
     *
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "damage.dice_count and damage.dice_count_expression are mutually exclusive")
    public boolean isDiceCountExclusive() {
        return diceCount == null || diceCountExpression == null;
    }

    /**
     * Mirrors the table's CHECK constraint, so a dry run rejects what the write would.
     *
     * @return false if both halves of the pair are set
     */
    @AssertTrue(message = "damage.modifier and damage.modifier_expression are mutually exclusive")
    public boolean isModifierExclusive() {
        return modifier == null || modifierExpression == null;
    }
}
