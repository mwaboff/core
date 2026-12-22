package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.AdvancementType;
import com.aboff.core.model.enums.Trait;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO representing a single advancement choice during level-up.
 * <p>
 * The choices in a level-up must fill exactly two slots. The fields required
 * depend on the advancement type chosen.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdvancementChoice {

    /**
     * The type of advancement chosen.
     */
    @NotNull(message = "Advancement type is required")
    private AdvancementType type;

    /**
     * The traits to boost (required for BOOST_TRAITS, exactly 2).
     */
    private List<Trait> traits;

    /**
     * The experience IDs to boost (required for BOOST_EXPERIENCES, exactly 2 different ones).
     */
    private List<Long> experienceIds;

    /**
     * The domain card ID to gain (required for GAIN_DOMAIN_CARD).
     */
    private Long domainCardId;

    /**
     * Whether to equip the gained domain card (used with GAIN_DOMAIN_CARD and FEATURE_DOMAIN_CARD).
     */
    @Builder.Default
    private Boolean equipDomainCard = false;

    /**
     * The subclass card ID (required for UPGRADE_SUBCLASS and MULTICLASS).
     */
    private Long subclassCardId;

    /**
     * The domain to gain from the new class (required for MULTICLASS). Must be one of that
     * class's domains the character cannot already access.
     */
    private Long multiclassDomainId;

    /**
     * Whether to automatically include the newly created tier transition experience
     * as the second target for BOOST_EXPERIENCES. When true, only 1 experience ID
     * is required instead of 2, and the tier transition experience is automatically
     * boosted as well. Only valid during tier transitions.
     */
    @Builder.Default
    private Boolean boostNewExperience = false;
}
