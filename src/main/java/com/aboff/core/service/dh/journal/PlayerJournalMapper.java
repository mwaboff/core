package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalPageRefResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalSessionResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalHitResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalResponse;
import com.aboff.core.model.enums.JournalPageKind;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

import static java.util.stream.Collectors.toSet;

/**
 * Turns a player's {@link VisibleJournal} into the answers players read. Game masters get answers of
 * their own, so that a field added for them can't reach a player.
 */
@Component
class PlayerJournalMapper {

    private static final int MAX_NEWS = 3;

    /**
     * Makes the start of the journal.
     *
     * @param campaignName the name of the campaign
     * @param journal the player's journal
     * @param news what is new in it, the latest first
     * @return the answer
     */
    PlayerJournalResponse toJournal(String campaignName, VisibleJournal journal, List<JournalNews.Item> news) {
        Set<String> newPageIds = news.stream().map(item -> item.page().id()).collect(toSet());
        return new PlayerJournalResponse(
                campaignName,
                JournalRevision.of(campaignName, journal),
                journal.pages().stream().map(page -> toEntry(page, newPageIds.contains(page.id()))).toList(),
                journal.characters(),
                news.stream().limit(MAX_NEWS).map(this::toNews).toList(),
                journal.lastSession().map(this::toLastTime).orElse(null));
    }

    /**
     * Makes one hit of a search.
     *
     * @param hit what was found in the player's journal
     * @return the answer
     */
    PlayerJournalHitResponse toHit(JournalSearch.Hit hit) {
        return new PlayerJournalHitResponse(
                hit.page().id(),
                hit.part() != null ? hit.part().id() : null,
                hit.page().kind(),
                hit.page().title(),
                hit.snippet());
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

    private PlayerJournalResponse.PageEntry toEntry(VisiblePage page, boolean isNew) {
        return new PlayerJournalResponse.PageEntry(
                page.id(), page.kind(), page.title(), page.summary(), toSession(page), isNew ? true : null);
    }

    private PlayerJournalResponse.News toNews(JournalNews.Item item) {
        VisiblePage page = item.page();
        VisiblePart part = item.part();
        return new PlayerJournalResponse.News(
                page.id(),
                part != null ? part.id() : null,
                page.kind(),
                page.title(),
                part != null ? part.heading() : null,
                page.audience().isForSome() || part != null && part.audience().isForSome());
    }

    private PlayerJournalResponse.LastTime toLastTime(VisiblePage session) {
        return new PlayerJournalResponse.LastTime(
                session.id(), session.title(), toSession(session), excerptOf(session));
    }

    /** The line under the title says it best. Without one, the text begins with what happened. */
    private String excerptOf(VisiblePage session) {
        if (session.summary() != null) {
            return session.summary();
        }
        return session.parts().stream()
                .map(part -> JournalText.plain(part.text()))
                .filter(text -> !text.isEmpty())
                .findFirst()
                .map(text -> JournalText.excerpt(text, 0))
                .orElse(null);
    }

    private JournalSessionResponse toSession(VisiblePage page) {
        return page.kind() == JournalPageKind.SESSION
                ? new JournalSessionResponse(page.sessionNumber(), page.sessionDate())
                : null;
    }
}
