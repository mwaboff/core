package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalPageRefResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalSessionResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalResponse;
import com.aboff.core.model.enums.JournalPageKind;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Turns a player's {@link VisibleJournal} into the answers players read. Game masters get answers of
 * their own, so that a field added for them can't reach a player.
 */
@Component
class PlayerJournalMapper {

    /**
     * Makes the start of the journal.
     *
     * @param campaignName the name of the campaign
     * @param journal the player's journal
     * @return the answer
     */
    PlayerJournalResponse toJournal(String campaignName, VisibleJournal journal) {
        return new PlayerJournalResponse(
                campaignName,
                journal.pages().stream().map(this::toEntry).toList(),
                journal.characters());
    }

    /**
     * Makes one page.
     *
     * @param page a page of the journal
     * @param journal the player's journal
     * @return the answer
     */
    PlayerJournalPageResponse toPage(VisiblePage page, VisibleJournal journal) {
        List<PlayerJournalPageResponse.Part> parts = page.parts().stream()
                .map(part -> new PlayerJournalPageResponse.Part(
                        part.id(), part.heading(), part.text(), part.audience().isForSome()))
                .toList();
        List<JournalPageRefResponse> mentionedIn = journal.pagesMentioning(page.id()).stream()
                .map(other -> new JournalPageRefResponse(other.id(), other.kind(), other.title()))
                .toList();
        return new PlayerJournalPageResponse(
                page.id(),
                page.kind(),
                page.title(),
                page.summary(),
                toSession(page),
                page.character(),
                page.audience().isForSome(),
                parts,
                mentionedIn);
    }

    private PlayerJournalResponse.PageEntry toEntry(VisiblePage page) {
        return new PlayerJournalResponse.PageEntry(
                page.id(), page.kind(), page.title(), page.summary(), toSession(page));
    }

    private JournalSessionResponse toSession(VisiblePage page) {
        return page.kind() == JournalPageKind.SESSION
                ? new JournalSessionResponse(page.sessionNumber(), page.sessionDate())
                : null;
    }
}
