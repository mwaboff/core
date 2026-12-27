package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.enums.JournalPageKind;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A campaign's journal as one viewer may see it. {@link JournalVisibility} makes it, and everything
 * that is sent to somebody is made from it and from nothing else.
 *
 * @param pages the pages: sessions first, the newest on top, then all others by title
 * @param characters the player characters of the campaign by name, each with the ID of its page if
 *                   the viewer may see that page
 * @param npcs the NPCs of the campaign by name; always empty in a player's journal
 */
record VisibleJournal(List<VisiblePage> pages, List<JournalCharacterResponse> characters,
                      List<JournalNpcResponse> npcs) {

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
     * Finds the page of the latest session.
     *
     * @return the session with the highest number the viewer may see, empty if there is none
     */
    Optional<VisiblePage> lastSession() {
        return pages.stream().filter(page -> page.kind() == JournalPageKind.SESSION).findFirst();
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
     * Finds the other pages that link to a page from the text of a part. Titles, headings and
     * summaries are plain text and don't count.
     *
     * @param pageId the ID of the page
     * @return the pages with a link in a text the viewer may see
     */
    List<VisiblePage> pagesMentioning(String pageId) {
        return pages.stream()
                .filter(page -> !page.id().equals(pageId))
                .filter(page -> page.parts().stream().anyMatch(part -> JournalText.mentions(part.text(), pageId)))
                .toList();
    }
}
