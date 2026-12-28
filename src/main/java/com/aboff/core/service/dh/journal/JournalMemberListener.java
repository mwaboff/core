package com.aboff.core.service.dh.journal;

import com.aboff.core.event.CampaignMemberChanged;
import com.aboff.core.repository.dh.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Takes back everything the journal gave to a player who is no longer in the campaign, and forgets
 * what they opened, so that they start anew if they come back.
 */
@Component
@RequiredArgsConstructor
class JournalMemberListener {

    private final CampaignRepository campaignRepository;
    private final JournalGrantRepository grantRepository;
    private final JournalSeenRepository seenRepository;

    /**
     * Runs inside the transaction that changes the campaign: either both happen or neither. Whoever
     * is still a player keeps everything, also while they are a game master.
     *
     * @param event who changed in which campaign
     */
    @EventListener
    void onMemberChanged(CampaignMemberChanged event) {
        if (!campaignRepository.getReferenceById(event.campaignId()).isPlayer(event.userId())) {
            grantRepository.deleteAll(grantRepository.findOfPlayer(event.campaignId(), event.userId()));
            seenRepository.deleteOfPlayer(event.campaignId(), event.userId());
        }
    }
}
