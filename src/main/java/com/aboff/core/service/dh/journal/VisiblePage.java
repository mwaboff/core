package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.enums.JournalPageKind;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A page of the journal as one viewer may see it: what they may not see isn't in here.
 * <p>
 * A new field needs a look at {@link JournalVisibility}: is it for players as well, and can its text
 * hold links?
 * </p>
 *
 * @param id the ID of the page
 * @param kind what the page is about
 * @param title the title to show: the character's name on a character's page
 * @param summary the line under the title, or null
 * @param sessionNumber the number of the session, or null
 * @param sessionDate the day of the session, or null
 * @param character the player character a {@code CHARACTER} page is about, or null
 * @param audience who the page is for
 * @param givenAt when a player was given the page; for a game master it says nothing. Never sent
 * @param parts the parts of the page, in order
 */
record VisiblePage(
        String id,
        JournalPageKind kind,
        String title,
        String summary,
        Integer sessionNumber,
        LocalDate sessionDate,
        JournalCharacterResponse character,
        JournalAudience audience,
        LocalDateTime givenAt,
        List<VisiblePart> parts) {
}
