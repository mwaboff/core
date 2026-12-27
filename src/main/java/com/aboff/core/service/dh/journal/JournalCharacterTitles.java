package com.aboff.core.service.dh.journal;

import com.aboff.core.event.CharacterApproved;
import com.aboff.core.event.CharacterRenamed;
import com.aboff.core.event.JournalChanged;
import com.aboff.core.repository.dh.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the stored title of a character's page up to date, so that the page still has the last name
 * after the character has left the campaign or was deleted.
 */
@Component
@RequiredArgsConstructor
class JournalCharacterTitles {

    private final CampaignRepository campaignRepository;
    private final JournalPageRepository pageRepository;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Stores the new name in the transaction that renames the character. The campaign is locked
     * first, like for every change to its journal: a page that is being made or saved at the same
     * moment would otherwise keep the old name.
     *
     * @param event the character and its new name
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCharacterRenamed(CharacterRenamed event) {
        for (Long campaignId : campaignRepository.findActiveCampaignIdsByCharacterSheetId(event.sheetId())) {
            campaignRepository.findActiveByIdForUpdate(campaignId);
            storeName(campaignId, event.sheetId(), event.name());
        }
    }

    /**
     * Stores the name of a character who comes back and was renamed in the meantime. Other campaigns
     * the character is in stay untouched: locking them after this one could end in a deadlock.
     *
     * @param event the campaign, which is locked already, and the character
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onCharacterApproved(CharacterApproved event) {
        storeName(event.campaignId(), event.sheetId(), event.name());
    }

    private void storeName(Long campaignId, Long sheetId, String name) {
        if (pageRepository.renameCharacter(campaignId, sheetId, name) > 0) {
            eventPublisher.publishEvent(new JournalChanged(campaignId));
        }
    }
}
