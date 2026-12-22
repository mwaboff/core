package com.aboff.core.model.dto.dh.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * DTO representing a level-up request for a character sheet.
 * <p>
 * Contains the advancement choices, optional domain card operations,
 * and tier transition data required to level up a character.
 * </p>
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class LevelUpRequest {

    /**
     * The advancements applied during this level-up.
     * <p>
     * The player-chosen entries must fill exactly two slots: one entry for an advancement that
     * costs both slots ({@code BOOST_PROFICIENCY}, {@code MULTICLASS}), otherwise two entries.
     * The list may additionally include any number of
     * {@link com.aboff.core.model.enums.AdvancementType#FEATURE_DOMAIN_CARD} entries granted by
     * subclass features, which fill no slot. The slot total is enforced in
     * {@code LevelUpService.validateLevelUpRequest}. Subclass upgrades are applied in list order.
     * </p>
     */
    @NotNull(message = "Advancements are required")
    @Size(min = 1, message = "At least 1 advancement is required")
    @Valid
    private List<AdvancementChoice> advancements;

    /**
     * Description for the new experience gained on tier transition.
     * Required when leveling up crosses a tier boundary.
     */
    private String newExperienceDescription;

    /**
     * ID of a new domain card to add during Step 4.
     */
    private Long newDomainCardId;

    /**
     * Whether to equip the new domain card from Step 4.
     */
    @Builder.Default
    private Boolean equipNewDomainCard = false;

    /**
     * ID of a domain card to unequip to make room for a new equipped card.
     */
    private Long unequipDomainCardId;

    /**
     * Optional domain card trade. At most one is allowed per level-up.
     */
    @Valid
    private List<DomainCardTradeRequest> trades;

    /**
     * Training picks for eligible companions during this level-up.
     * <p>
     * Every eligible companion (active, {@code advancesOnLevelUp}, existed before this
     * level-up) must have exactly as many entries here as its computed {@code picksAvailable}
     * (1, plus a Beastbound Specialization/Mastery bonus if taken this same level-up).
     * </p>
     */
    @Valid
    private List<CompanionTrainingChoice> companionTrainings;

    /**
     * The automatic Experience each eligible companion gains on a tier transition.
     * Only consulted when this level-up crosses a tier boundary; silently ignored otherwise.
     */
    @Valid
    private List<CompanionExperienceGrant> companionExperiences;

    /**
     * The id of a companion this level-up granted, set by the frontend's two-phase submit.
     * <p>
     * Covers both "a brand-new companion was just created via {@code POST /api/dh/companions}"
     * (active, {@code origin = MANUAL}) and "a previously soft-deleted companion is being
     * restored" (soft-deleted, {@code origin = SUBCLASS_FEATURE}, matching
     * {@code originSubclassCardId}) -- only valid when one of this request's advancements
     * multiclasses into a subclass whose foundation card carries the "Companion" feature.
     * </p>
     */
    private Long newCompanionId;
}
