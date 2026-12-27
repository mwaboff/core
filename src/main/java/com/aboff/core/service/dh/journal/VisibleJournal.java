package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTableNoteResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTextPictureResponse;
import com.aboff.core.model.enums.JournalPageKind;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import static java.util.stream.Collectors.toSet;

/**
 * A campaign's journal as one viewer may see it. {@link JournalVisibility} makes it, and everything
 * that is sent to somebody is made from it and from nothing else.
 *
 * @param pages the pages: sessions first, the newest on top, then all others by title
 * @param pictures the pictures that are on the pages or in their texts, by ID. In a game master's journal
 *                 all pictures of the campaign
 * @param characters the player characters of the campaign by name, each with the ID of its page if
 *                   the viewer may see that page
 * @param npcs the NPCs of the campaign by name; always empty in a player's journal
 * @param table what is on the table, or null
 * @param fear the Fear, null if the viewer may not see it
 */
record VisibleJournal(List<VisiblePage> pages, Map<String, JournalTextPictureResponse> pictures,
                      List<JournalCharacterResponse> characters, List<JournalNpcResponse> npcs,
                      VisibleTable table, VisibleFear fear) {

    /**
     * Finds a page.
     *
     * @param pageId the ID of the page
     * @return the page, empty if there is none or the viewer may not see it
     */
    Optional<VisiblePage> page(String pageId) {
        return pages.stream().filter(page -> page.id().equals(pageId)).findFirst();
    }

    /**
     * Finds which pictures the viewer may see.
     *
     * @return their IDs
     */
    Set<String> pictureIds() {
        return pictures.keySet();
    }

    /**
     * Finds the pictures that texts of this journal show, so that room can be made for them before
     * they are loaded.
     *
     * @param texts parts, or the texts of lines
     * @return each picture once, in the order of the texts
     */
    List<JournalTextPictureResponse> picturesIn(List<VisiblePart> texts) {
        return texts.stream()
                .flatMap(part -> JournalText.pictures(part.text()).stream())
                .distinct()
                .map(pictures::get)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Finds the maps.
     *
     * @return the IDs of their pages
     */
    Set<String> mapIds() {
        return pages.stream().filter(page -> page.kind() == JournalPageKind.MAP).map(VisiblePage::id).collect(toSet());
    }

    /**
     * Finds the page a pin leads to.
     *
     * @param pin a pin of this journal
     * @return the page, empty if the pin leads nowhere as far as the viewer may know
     */
    Optional<VisiblePage> pageBehind(VisiblePin pin) {
        return Optional.ofNullable(pin.linkPageId()).flatMap(this::page);
    }

    /**
     * Leaves out what can change without a {@link com.aboff.core.event.JournalChanged}: the characters,
     * which belong to their sheets, and the line that is written live, which players get as it is typed.
     * If a live connection compared them, it would find out about such a change only with the next one,
     * and so let its reader notice when that is a hidden one.
     *
     * @param liveLineId the ID of the line that is written live, or null
     * @return the rest
     */
    VisibleJournal withoutUnannounced(String liveLineId) {
        return new VisibleJournal(pages.stream().map(page -> page.withoutUnannounced(liveLineId)).toList(),
                pictures, List.of(), npcs, table, fear);
    }

    /**
     * Finds the page of the session that is being played.
     *
     * @return the session, empty if none runs or the viewer may not see it
     */
    Optional<VisiblePage> runningSession() {
        return pages.stream().filter(VisiblePage::isRunning).findFirst();
    }

    /**
     * Finds the page of the latest session before the running one.
     *
     * @return the session with the highest number the viewer may see, empty if there is none
     */
    Optional<VisiblePage> lastSession() {
        return pages.stream().filter(page -> page.kind() == JournalPageKind.SESSION && !page.isRunning()).findFirst();
    }

    /**
     * Says what is on the table.
     *
     * @return just enough to name it and to notice when it is shown again, or null if nothing is
     */
    JournalTableNoteResponse toTableNote() {
        return table == null
                ? null
                : page(table.pageId())
                        .map(page -> new JournalTableNoteResponse(
                                page.id(), page.kind(), page.title(), page.picture(), table.since()))
                        .orElse(null);
    }

    /**
     * Works out the number of the next session. For a game master's journal: a player's may lack some.
     *
     * @return the highest number plus one
     */
    int nextSessionNumber() {
        return 1 + pages.stream()
                .map(VisiblePage::sessionNumber)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(0);
    }

    /**
     * Finds the other pages that link to a page from a pin or from the text of a part or line. Titles,
     * headings, summaries and labels are plain text and don't count.
     *
     * @param pageId the ID of the page
     * @return the pages with such a link that the viewer may see
     */
    List<VisiblePage> pagesMentioning(String pageId) {
        return pages.stream()
                .filter(page -> !page.id().equals(pageId))
                .filter(page -> page.texts().stream().anyMatch(part -> JournalText.mentions(part.text(), pageId))
                        || page.pins().stream().anyMatch(pin -> pageId.equals(pin.linkPageId())))
                .toList();
    }
}
