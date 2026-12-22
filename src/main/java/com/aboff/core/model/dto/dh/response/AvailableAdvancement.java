package com.aboff.core.model.dto.dh.response;

import com.aboff.core.model.enums.AdvancementType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO representing an available advancement option during level-up.
 * <p>
 * Options that cannot be picked any more are still listed, with {@code remaining} 0 and a reason.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AvailableAdvancement {

    /**
     * The advancement type.
     */
    private AdvancementType type;

    /**
     * Short player-facing description of the option.
     */
    private String description;

    /**
     * How many of the level-up's two slots this option fills (1 or 2).
     */
    private int cost;

    /**
     * How many times each tier's option block offers this option.
     */
    private int limitPerTier;

    /**
     * How many times this option was already taken during the tier being levelled in.
     */
    private int usedInTier;

    /**
     * How many more times this option can be picked, including picks left over from earlier tiers.
     */
    private int remaining;

    /**
     * Advancement types that cannot be combined freely with this one: taking either uses up one
     * tier's option of the other.
     */
    private List<AdvancementType> mutuallyExclusiveWith;

    /**
     * Player-facing reason the option cannot be picked, or null while {@code remaining} is above 0.
     */
    private String unavailableReason;
}
