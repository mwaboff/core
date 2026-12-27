package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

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

    /**
     * Finds a page, whether or not anybody sees it.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @return the page, empty if this campaign has none with this ID
     */
    @Query("SELECT p FROM JournalPage p WHERE p.id = :pageId AND p.campaign.id = :campaignId")
    Optional<JournalPage> findOfCampaign(@Param("campaignId") Long campaignId, @Param("pageId") String pageId);

    /**
     * Finds the page a character sheet is tied to, whether or not the sheet is still in the campaign.
     *
     * @param campaignId the ID of the campaign
     * @param sheetId the ID of the sheet
     * @return the ID of the page, empty if there is none
     */
    @Query("SELECT p.id FROM JournalPage p WHERE p.campaign.id = :campaignId AND p.characterSheet.id = :sheetId")
    Optional<String> findIdBySheet(@Param("campaignId") Long campaignId, @Param("sheetId") Long sheetId);

    /**
     * Stores the name of a player character as the title of its page. A character who isn't in the
     * campaign any more doesn't change its page.
     *
     * @param campaignId the ID of the campaign
     * @param sheetId the ID of the character's sheet
     * @param name the character's name
     * @return the number of pages, 0 or 1
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE JournalPage p SET p.title = :name "
            + "WHERE p.campaign.id = :campaignId AND p.characterSheet.id = :sheetId "
            + "AND p.kind = com.aboff.core.model.enums.JournalPageKind.CHARACTER "
            + "AND EXISTS (SELECT 1 FROM Campaign c JOIN c.playerCharacters s "
            + "WHERE c.id = :campaignId AND s.id = :sheetId)")
    int renameCharacter(@Param("campaignId") Long campaignId, @Param("sheetId") Long sheetId,
                        @Param("name") String name);

    /**
     * Deletes a page. The database deletes everything that belongs to it.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @return the number of pages, 0 if this campaign has no such page
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM JournalPage p WHERE p.id = :pageId AND p.campaign.id = :campaignId")
    int deleteOfCampaign(@Param("campaignId") Long campaignId, @Param("pageId") String pageId);
}
