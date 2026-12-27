package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalSeen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for when players last opened the journals' pages. Not public, see
 * {@link JournalPageRepository}.
 */
interface JournalSeenRepository extends JpaRepository<JournalSeen, JournalSeen.Key> {

    /**
     * Finds the pages of a campaign's journal that a player has opened.
     *
     * @param campaignId the ID of the campaign
     * @param userId the ID of the player
     * @return one entry for each page they opened, also for pages they may no longer see
     */
    @Query("SELECT s FROM JournalSeen s WHERE s.page.campaign.id = :campaignId AND s.user.id = :userId")
    List<JournalSeen> findOfPlayer(@Param("campaignId") Long campaignId, @Param("userId") Long userId);
}
