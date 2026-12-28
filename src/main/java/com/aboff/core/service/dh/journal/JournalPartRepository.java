package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repository for the parts of the journals' pages. Not public, see {@link JournalPageRepository}.
 */
interface JournalPartRepository extends JpaRepository<JournalPart, String> {

    /**
     * Finds every part of every page of a campaign's journal, hidden ones included.
     *
     * @param campaignId the ID of the campaign
     * @return the parts, those of one page in the order they stand on it; its lines are among them
     */
    @Query("SELECT p FROM JournalPart p WHERE p.page.campaign.id = :campaignId ORDER BY p.position, p.id")
    List<JournalPart> findAllOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Finds the text of every part of a campaign's journal.
     *
     * @param campaignId the ID of the campaign
     * @return the texts as typed, without the headings
     */
    @Query("SELECT p.body FROM JournalPart p WHERE p.page.campaign.id = :campaignId")
    List<String> findTexts(@Param("campaignId") Long campaignId);

    /**
     * Finds a line.
     *
     * @param campaignId the ID of the campaign
     * @param lineId the ID of the line
     * @return the line, empty if this campaign has none with this ID; also if it is another part
     */
    @Query("SELECT p FROM JournalPart p WHERE p.id = :lineId AND p.isLine = TRUE AND p.page.campaign.id = :campaignId")
    Optional<JournalPart> findLine(@Param("campaignId") Long campaignId, @Param("lineId") String lineId);

    /**
     * Finds the line that a request with this key made.
     *
     * @param campaignId the ID of the campaign
     * @param key the key
     * @return the line, empty if there is none
     */
    @Query("SELECT p FROM JournalPart p WHERE p.sentKey = :key AND p.page.campaign.id = :campaignId")
    Optional<JournalPart> findLineByKey(@Param("campaignId") Long campaignId, @Param("key") String key);

    /**
     * Counts the lines of a session.
     *
     * @param pageId the ID of its page
     * @return the number of lines
     */
    @Query("SELECT COUNT(p) FROM JournalPart p WHERE p.page.id = :pageId AND p.isLine = TRUE")
    long countLines(@Param("pageId") String pageId);

    /**
     * Finds the place after the last line of a session.
     *
     * @param pageId the ID of its page
     * @return the position for a new line
     */
    @Query("SELECT COALESCE(MAX(p.position), -1) + 1 FROM JournalPart p WHERE p.page.id = :pageId AND p.isLine = TRUE")
    int findNextLinePosition(@Param("pageId") String pageId);

    /**
     * Counts the text of a campaign's journal.
     *
     * @param campaignId the ID of the campaign
     * @return the characters in all headings and texts
     */
    @Query("SELECT COALESCE(SUM(LENGTH(p.body) + LENGTH(COALESCE(p.heading, ''))), 0) FROM JournalPart p "
            + "WHERE p.page.campaign.id = :campaignId")
    long countCharacters(@Param("campaignId") Long campaignId);
}
