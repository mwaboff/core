package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalShowing;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for what was on the table during the sessions. Not public, see
 * {@link JournalPageRepository}.
 */
interface JournalShowingRepository extends JpaRepository<JournalShowing, JournalShowing.Key> {

    /**
     * Finds what was shown in all sessions of a campaign.
     *
     * @param campaignId the ID of the campaign
     * @return the showings, the oldest first
     */
    @Query("SELECT s FROM JournalShowing s WHERE s.sessionPage.campaign.id = :campaignId ORDER BY s.shownAt")
    List<JournalShowing> findAllOfCampaign(@Param("campaignId") Long campaignId);
}
