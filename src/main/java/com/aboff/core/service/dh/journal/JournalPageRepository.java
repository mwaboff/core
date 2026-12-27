package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Repository for the pages of the journals. Like the others of this package it is not public, so
 * that nothing outside can read a page without {@link JournalVisibility}.
 */
interface JournalPageRepository extends JpaRepository<JournalPage, String> {

    /**
     * Finds every page of a campaign's journal, hidden ones included.
     *
     * @param campaignId the ID of the campaign
     * @return the pages, in no particular order
     */
    @Query("SELECT p FROM JournalPage p WHERE p.campaign.id = :campaignId")
    List<JournalPage> findAllOfCampaign(@Param("campaignId") Long campaignId);
}
