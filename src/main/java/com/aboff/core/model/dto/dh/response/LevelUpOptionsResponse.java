package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * DTO representing the available options for a character's next level-up.
 * <p>
 * Provides information about the level transition, available advancements,
 * domain card constraints, and accessible domains.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LevelUpOptionsResponse {

    /**
     * The character's current level.
     */
    private int currentLevel;

    /**
     * The level the character will reach after leveling up.
     */
    private int nextLevel;

    /**
     * The tier corresponding to the current level.
     */
    private int currentTier;

    /**
     * The tier corresponding to the next level.
     */
    private int nextTier;

    /**
     * Whether this level-up crosses a tier boundary.
     */
    private boolean isTierTransition;

    /**
     * Available advancements with remaining usage counts.
     */
    private List<AvailableAdvancement> availableAdvancements;

    /**
     * Highest domain card level allowed after this level-up, which is the level being reached.
     */
    private int domainCardLevelCap;

    /**
     * Highest card level allowed for the extra-domain-card advancement, given which tiers' slots
     * for it are still open. The first entry of {@link #gainDomainCardLevelCaps}, or null when no
     * slot is open.
     */
    private Integer gainDomainCardLevelCap;

    /**
     * Highest card level allowed for each remaining extra-domain-card pick, highest open slot
     * first. Empty when no slot is open.
     */
    private List<Integer> gainDomainCardLevelCaps;

    /**
     * IDs of domains accessible to this character through their subclass paths.
     */
    private Set<Long> accessibleDomainIds;

    /**
     * The highest card level allowed in each accessible domain, one entry per domain.
     */
    private List<DomainAccessResponse> domainAccess;

    /**
     * Number of currently equipped domain cards.
     */
    private long equippedDomainCardCount;

    /**
     * Maximum number of equipped domain cards allowed.
     */
    private int maxEquippedDomainCards;

    /**
     * Training options for every companion eligible to advance this level-up. Empty if the
     * character has no eligible companions.
     */
    private List<CompanionLevelUpOptionsResponse> companionTraining;

    /**
     * Soft-deleted, subclass-feature-granted companions on this sheet that could be restored if
     * the granting subclass path is re-taken via a {@code MULTICLASS} advancement this level-up.
     * The frontend matches these against whichever subclass card the player picks -- the
     * backend does not enumerate available multiclass targets anywhere today.
     */
    private List<CompanionResponse> restorableCompanions;
}
