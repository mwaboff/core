package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalFearResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPageRefResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTableResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalHitResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalResponse;
import com.aboff.core.model.entity.dh.Campaign;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toSet;

/**
 * Turns a player's {@link VisibleJournal} into the answers players read. Game masters get answers of
 * their own, so that a field added for them can't reach a player.
 */
@Component
class PlayerJournalMapper {

    private static final int MAX_NEWS = 3;
    private static final int LINES_ON_TABLE = 3;

    /**
     * Makes the start of the journal.
     *
     * @param campaignName the name of the campaign
     * @param journal the player's journal
     * @param news what is new in it, in the order to show it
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
                journal.lastSession().map(this::toLastTime).orElse(null),
                journal.toTableNote(),
                toFear(journal.fear()));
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
                hit.page().picture(),
                hit.snippet(),
                hit.page().isForSome(Stream.of(hit.audience())));
    }

    /**
     * Makes one page.
     *
     * @param page a page of the journal
     * @param journal the player's journal
     * @return the answer
     */
    PlayerJournalPageResponse toPage(VisiblePage page, VisibleJournal journal) {
        return toPageMentionedIn(page, journal,
                journal.pagesMentioning(page.id()).stream().map(VisiblePage::toRef).toList());
    }

    /**
     * Makes the table.
     *
     * @param journal what {@link JournalVisibility#forTable} left of the player's journal
     * @return the answer
     */
    JournalTableResponse toTable(VisibleJournal journal) {
        List<VisibleLine> allLines = journal.runningSession().map(VisiblePage::lines).orElse(List.of());
        List<VisibleLine> lines = allLines.subList(Math.max(0, allLines.size() - LINES_ON_TABLE), allLines.size());
        VisiblePage page = journal.table() == null ? null : journal.page(journal.table().pageId()).orElseThrow();
        return new JournalTableResponse(
                page == null ? null : toPageMentionedIn(page, journal, null),
                lines.stream().map(this::toLine).toList(),
                journal.picturesIn(lines.stream().map(VisibleLine::part).toList()),
                toFear(journal.fear()));
    }

    private PlayerJournalPageResponse toPageMentionedIn(VisiblePage page, VisibleJournal journal,
                                                        List<JournalPageRefResponse> mentionedIn) {
        List<PlayerJournalPageResponse.Part> parts = page.parts().stream()
                .map(part -> new PlayerJournalPageResponse.Part(
                        part.id(), part.heading(), part.text(), part.audience().isForSome()))
                .toList();
        return new PlayerJournalPageResponse(
                page.id(),
                page.kind(),
                page.title(),
                page.summary(),
                page.picture(),
                page.toSession(),
                page.character(),
                page.audience().isForSome(),
                parts,
                page.lines().stream().map(this::toLine).toList(),
                page.pins().stream().map(pin -> toPin(pin, journal)).toList(),
                journal.picturesIn(page.texts()),
                mentionedIn);
    }

    private PlayerJournalPageResponse.Line toLine(VisibleLine line) {
        return new PlayerJournalPageResponse.Line(line.part().id(), line.part().text(), line.at(),
                line.isLive() ? true : null, line.part().audience().isForSome());
    }

    private PlayerJournalPageResponse.Pin toPin(VisiblePin pin, VisibleJournal journal) {
        return new PlayerJournalPageResponse.Pin(pin.id(), pin.x(), pin.y(), pin.label(), pin.sign(),
                pin.audience().isForSome(), journal.pageBehind(pin).map(this::toPinLink).orElse(null));
    }

    private PlayerJournalPageResponse.PinLink toPinLink(VisiblePage page) {
        return new PlayerJournalPageResponse.PinLink(page.id(), page.kind(), page.title(), page.summary(), page.picture());
    }

    private JournalFearResponse toFear(VisibleFear fear) {
        return fear == null ? null : new JournalFearResponse(fear.value(), Campaign.MAX_FEAR);
    }

    private PlayerJournalResponse.PageEntry toEntry(VisiblePage page, boolean isNew) {
        return new PlayerJournalResponse.PageEntry(
                page.id(), page.kind(), page.title(), page.summary(), page.picture(), page.toSession(),
                isNew ? true : null, page.isForSome(page.everythingOnIt()));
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
                page.picture(),
                item.isForSome());
    }

    private PlayerJournalResponse.LastTime toLastTime(VisiblePage session) {
        return new PlayerJournalResponse.LastTime(
                session.id(), session.title(), session.toSession(), session.picture(), excerptOf(session));
    }

    /** The line under the title says it best. Without one, the text begins with what happened. */
    private String excerptOf(VisiblePage session) {
        if (session.summary() != null) {
            return session.summary();
        }
        return session.texts().stream()
                .map(part -> JournalText.plain(part.text()))
                .filter(text -> !text.isEmpty())
                .findFirst()
                .map(text -> JournalText.excerpt(text, 0))
                .orElse(null);
    }
}
