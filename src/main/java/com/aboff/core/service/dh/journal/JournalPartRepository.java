package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for the parts of the journals' pages. Not public, see {@link JournalPageRepository}.
 */
interface JournalPartRepository extends JpaRepository<JournalPart, String> {

    /**
     * Finds every part of every page of a campaign's journal, hidden ones included.
     *
     * @param campaignId the ID of the campaign
     * @return the parts, those of one page in the order they stand on it
     */
    @Query("SELECT p FROM JournalPart p WHERE p.page.campaign.id = :campaignId ORDER BY p.position, p.id")
    List<JournalPart> findAllOfCampaign(@Param("campaignId") Long campaignId);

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
