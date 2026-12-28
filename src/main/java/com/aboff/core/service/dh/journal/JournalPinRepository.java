package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Repository for the pins on the journals' maps. Not public, see {@link JournalPageRepository}.
 */
interface JournalPinRepository extends JpaRepository<JournalPin, String> {

    /**
     * Finds every pin on every map of a campaign's journal, hidden ones included.
     *
     * @param campaignId the ID of the campaign
     * @return the pins from top to bottom, those at one height from left to right. So their order says
     *         nothing that their places don't
     */
    @Query("SELECT p FROM JournalPin p WHERE p.page.campaign.id = :campaignId ORDER BY p.y, p.x, p.id")
    List<JournalPin> findAllOfCampaign(@Param("campaignId") Long campaignId);

    /**
     * Finds a pin.
     *
     * @param campaignId the ID of the campaign
     * @param pinId the ID of the pin
     * @return the pin, empty if this campaign has none with this ID
     */
    @Query("SELECT p FROM JournalPin p WHERE p.id = :pinId AND p.page.campaign.id = :campaignId")
    Optional<JournalPin> findOfCampaign(@Param("campaignId") Long campaignId, @Param("pinId") String pinId);
}
