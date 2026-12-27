package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalSeen;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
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

    /**
     * Forgets which pages of a campaign's journal a player has opened.
     *
     * @param campaignId the ID of the campaign
     * @param userId the ID of the player
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM JournalSeen s WHERE s.user.id = :userId "
            + "AND s.page.id IN (SELECT p.id FROM JournalPage p WHERE p.campaign.id = :campaignId)")
    void deleteOfPlayer(@Param("campaignId") Long campaignId, @Param("userId") Long userId);

    /**
     * Changes when a player last opened a page.
     *
     * @param userId the ID of the player
     * @param pageId the ID of the page
     * @param seenAt the time
     * @return the number of marks, 0 if they never opened it before
     */
    @Modifying
    @Transactional
    @Query("UPDATE JournalSeen s SET s.seenAt = :seenAt WHERE s.user.id = :userId AND s.page.id = :pageId")
    int update(@Param("userId") Long userId, @Param("pageId") String pageId, @Param("seenAt") LocalDateTime seenAt);

    /**
     * Stores that a player opened a page for the first time. Nothing happens if another request was
     * faster or the page is gone.
     *
     * @param userId the ID of the player
     * @param pageId the ID of the page
     * @param seenAt the time
     */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = "INSERT INTO journal_seen (user_id, page_id, seen_at) "
            + "SELECT CAST(:userId AS BIGINT), p.id, CAST(:seenAt AS TIMESTAMP) FROM journal_pages p "
            + "WHERE p.id = :pageId ON CONFLICT DO NOTHING")
    void insert(@Param("userId") Long userId, @Param("pageId") String pageId, @Param("seenAt") LocalDateTime seenAt);
}
