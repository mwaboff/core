package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPicture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Repository for the pictures of the journals. Not public, see {@link JournalPageRepository}.
 */
interface JournalPictureRepository extends JpaRepository<JournalPicture, String> {

    /**
     * Finds every picture of a campaign, whether or not anybody sees it.
     *
     * @param campaignId the ID of the campaign
     * @return the pictures, in no particular order
     */
    @Query("SELECT p FROM JournalPicture p WHERE p.campaign.id = :campaignId")
    List<JournalPicture> findAllOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Finds a picture.
     *
     * @param campaignId the ID of the campaign
     * @param pictureId the ID of the picture
     * @return the picture, empty if this campaign has none with this ID
     */
    @Query("SELECT p FROM JournalPicture p WHERE p.id = :pictureId AND p.campaign.id = :campaignId")
    Optional<JournalPicture> findOfCampaign(@Param("campaignId") Long campaignId, @Param("pictureId") String pictureId);

    /**
     * Counts the pictures of a campaign.
     *
     * @param campaignId the ID of the campaign
     * @return the number of pictures
     */
    @Query("SELECT COUNT(p) FROM JournalPicture p WHERE p.campaign.id = :campaignId")
    long countOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Adds up the files of a campaign.
     *
     * @param campaignId the ID of the campaign
     * @return their size in bytes
     */
    @Query("SELECT COALESCE(SUM(p.sizeBytes), 0) FROM JournalPicture p WHERE p.campaign.id = :campaignId")
    long sumBytesOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Adds up the files of all campaigns.
     *
     * @return their size in bytes
     */
    @Query("SELECT COALESCE(SUM(p.sizeBytes), 0) FROM JournalPicture p")
    long sumBytes();

    /**
     * Finds the older pictures of a campaign that aren't the picture of a page. A text may still use them.
     *
     * @param campaignId the ID of the campaign
     * @param before only pictures from before this time
     * @return the IDs
     */
    @Query("SELECT p.id FROM JournalPicture p WHERE p.campaign.id = :campaignId AND p.createdAt < :before "
            + "AND NOT EXISTS (SELECT 1 FROM JournalPage page WHERE page.picture = p)")
    Set<String> findIdsOnNoPage(@Param("campaignId") Long campaignId, @Param("before") LocalDateTime before);

    /**
     * Finds all campaigns with pictures, deleted ones included.
     *
     * @return the IDs of the campaigns
     */
    @Query("SELECT DISTINCT p.campaign.id FROM JournalPicture p")
    List<Long> findCampaignIds();

    /**
     * Finds all pictures.
     *
     * @return the IDs of the pictures
     */
    @Query("SELECT p.id FROM JournalPicture p")
    Set<String> findAllIds();
}
