package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.response.journal.GmJournalFearResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPageRefResponse;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.JournalPageKind;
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
                journal.nextSessionNumber(),
                journal.toTableNote(),
                toFear(journal.fear()));
    }

    /**
     * Makes one page.
     *
     * @param page a page of the journal
     * @param journal the game master's journal
     * @return the answer
     */
    GmJournalPageResponse toPage(VisiblePage page, VisibleJournal journal) {
        return toSavedPage(page, journal, null);
    }

    /**
     * Makes the answer to a save.
     *
     * @param page a page of the journal
     * @param journal the game master's journal
     * @param change the parts whose audience the save changed
     * @return the answer
     */
    GmJournalPageResponse toSavedPage(VisiblePage page, VisibleJournal journal, JournalAudienceChangeDto change) {
        List<GmJournalPageResponse.Part> parts = page.parts().stream()
                .map(part -> new GmJournalPageResponse.Part(
                        part.id(), part.heading(), part.text(), part.audience().toDto(),
                        JournalRevision.stampOf(part, page)))
                .toList();
        return new GmJournalPageResponse(
                page.id(),
                page.version(),
                page.kind(),
                page.title(),
                page.summary(),
                page.picture(),
                page.toSession(),
                page.character(),
                page.npc(),
                page.audience().toDto(),
                JournalRevision.ofReaders(page),
                JournalRevision.stampOf(page),
                parts,
                page.lines().stream().map(line -> toLine(line, page)).toList(),
                page.pins().stream().map(pin -> toPin(pin, page, journal)).toList(),
                journal.picturesIn(page.texts()),
                page.kind() == JournalPageKind.SESSION ? toRefs(page.shown(), journal) : null,
                journal.pagesMentioning(page.id()).stream().map(VisiblePage::toRef).toList(),
                change);
    }

    /**
     * Makes one line of a session.
     *
     * @param line the line
     * @param session the page it is on
     * @return the answer
     */
    GmJournalPageResponse.Line toLine(VisibleLine line, VisiblePage session) {
        return new GmJournalPageResponse.Line(line.part().id(), line.part().text(), line.at(),
                line.isLive() ? true : null, line.step(), line.part().audience().toDto(),
                JournalRevision.ofReaders(session, line.part().audience()), JournalRevision.stampOf(line.part(), session));
    }

    /**
     * Makes one pin of a map.
     *
     * @param pin the pin
     * @param map the page it is on
     * @param journal the game master's journal
     * @return the answer
     */
    GmJournalPageResponse.Pin toPin(VisiblePin pin, VisiblePage map, VisibleJournal journal) {
        return new GmJournalPageResponse.Pin(pin.id(), pin.x(), pin.y(), pin.label(), pin.sign(),
                journal.pageBehind(pin).map(VisiblePage::toRef).orElse(null), pin.audience().toDto(),
                JournalRevision.ofReaders(map, pin.audience()), JournalRevision.stampOf(pin, map));
    }

    /**
     * Makes the answer about the Fear.
     *
     * @param fear the Fear
     * @return the answer
     */
    GmJournalFearResponse toFear(VisibleFear fear) {
        return new GmJournalFearResponse(fear.value(), Campaign.MAX_FEAR, fear.isShared());
    }

    private List<JournalPageRefResponse> toRefs(List<String> pageIds, VisibleJournal journal) {
        return pageIds.stream().flatMap(id -> journal.page(id).stream()).map(VisiblePage::toRef).toList();
    }

    private GmJournalResponse.PageEntry toEntry(VisiblePage page) {
        return new GmJournalResponse.PageEntry(page.id(), page.kind(), page.title(), page.summary(),
                page.picture(), page.toSession(), page.npc(), page.audience().toDto());
    }
}
