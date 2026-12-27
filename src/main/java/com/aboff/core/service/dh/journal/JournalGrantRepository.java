package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalGrant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for what players were given by name. Not public, see {@link JournalPageRepository}.
 */
interface JournalGrantRepository extends JpaRepository<JournalGrant, Long> {

    /**
     * Finds the grants on everything in a campaign's journal. One condition over pages, parts and pins could
     * use no index, and the database would read the grants of all campaigns.
     *
     * @param campaignId the ID of the campaign
     * @return the grants of all players
     */
    @Query("SELECT g FROM JournalGrant g WHERE g.page.campaign.id = :campaignId "
            + "UNION ALL SELECT g FROM JournalGrant g WHERE g.part.page.campaign.id = :campaignId "
            + "UNION ALL SELECT g FROM JournalGrant g WHERE g.pin.page.campaign.id = :campaignId")
    List<JournalGrant> findAllOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Finds the grants on one page, part or pin.
     *
     * @param targetId the ID of the page, part or pin
     * @return its grants, those that don't count at the moment included
     */
    @Query("SELECT g FROM JournalGrant g WHERE g.page.id = :targetId OR g.part.id = :targetId "
            + "OR g.pin.id = :targetId")
    List<JournalGrant> findOfTarget(@Param("targetId") String targetId);

    /**
     * Finds the grants one player has in a campaign's journal.
     *
     * @param campaignId the ID of the campaign
     * @param userId the ID of the player
     * @return the player's own grants
     */
    @Query("SELECT g FROM JournalGrant g LEFT JOIN g.page page LEFT JOIN g.part part LEFT JOIN part.page partPage "
            + "LEFT JOIN g.pin pin LEFT JOIN pin.page pinPage "
            + "WHERE g.user.id = :userId AND (page.campaign.id = :campaignId OR partPage.campaign.id = :campaignId "
            + "OR pinPage.campaign.id = :campaignId)")
    List<JournalGrant> findOfPlayer(@Param("campaignId") Long campaignId, @Param("userId") Long userId);
}
