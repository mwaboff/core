package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.model.entity.dh.Campaign;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Turns a game master's {@link VisibleJournal} into the answers for game masters. Players get those of
 * {@link PlayerJournalMapper}.
 */
@Component
class GmJournalMapper {

    /**
     * Makes the start of the journal.
     *
     * @param campaign the campaign
     * @param journal the game master's journal
     * @param players everyone a page can be for by name
     * @return the answer
     */
    GmJournalResponse toJournal(Campaign campaign, VisibleJournal journal, List<GmJournalResponse.Player> players) {
        return new GmJournalResponse(
                campaign.getName(),
                JournalRevision.forGameMaster(campaign, journal, players),
                campaign.isEnded(),
                journal.pages().stream().map(this::toEntry).toList(),
                journal.characters(),
                journal.npcs(),
                players,
                journal.nextSessionNumber());
    }

    /**
     * Makes one page.
     *
     * @param page a page of the journal
     * @param journal the game master's journal
     * @return the answer
     */
    GmJournalPageResponse toPage(VisiblePage page, VisibleJournal journal) {
        List<GmJournalPageResponse.Part> parts = page.parts().stream()
                .map(part -> new GmJournalPageResponse.Part(
                        part.id(), part.heading(), part.text(), part.audience().toDto()))
                .toList();
        return new GmJournalPageResponse(
                page.id(),
                page.version(),
                page.kind(),
                page.title(),
                page.summary(),
                page.toSession(),
                page.character(),
                page.npc(),
                page.audience().toDto(),
                parts,
                journal.pagesMentioning(page.id()).stream().map(VisiblePage::toRef).toList());
    }

    private GmJournalResponse.PageEntry toEntry(VisiblePage page) {
        return new GmJournalResponse.PageEntry(page.id(), page.kind(), page.title(), page.summary(),
                page.toSession(), page.npc(), page.audience().toDto());
    }
}
