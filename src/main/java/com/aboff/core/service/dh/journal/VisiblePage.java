package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPageRefResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalSessionResponse;
import com.aboff.core.model.enums.JournalPageKind;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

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
 * @param picture its picture, or null
 * @param sessionNumber the number of the session, or null
 * @param sessionDate the day of the session, or null
 * @param isRunning whether it is the session that is being played
 * @param character the player character a {@code CHARACTER} page is about, or null
 * @param npc the NPC a {@code PERSON} page is about, or null; always null in a player's journal
 * @param audience who the page is for
 * @param givenAt when a player was given the page; for a game master it says nothing. Never sent
 * @param version goes up with each change of the contents; null in a player's journal
 * @param parts the parts of the page, in order
 * @param lines the lines of the session, the oldest first
 * @param pins the pins on a map, from top to bottom
 * @param shown the IDs of the pages that were on the table while the session ran, the first one first;
 *              always empty in a player's journal
 * @param playerIds everyone who is a player now and doesn't run the campaign; always empty in a player's
 *                  journal
 */
record VisiblePage(
        String id,
        JournalPageKind kind,
        String title,
        String summary,
        JournalPictureResponse picture,
        Integer sessionNumber,
        LocalDate sessionDate,
        boolean isRunning,
        JournalCharacterResponse character,
        JournalNpcResponse npc,
        JournalAudience audience,
        LocalDateTime givenAt,
        Integer version,
        List<VisiblePart> parts,
        List<VisibleLine> lines,
        List<VisiblePin> pins,
        List<String> shown,
        Set<Long> playerIds) {

    /**
     * Collects everything on the page that has a text of its own.
     *
     * @return the parts, then the lines
     */
    List<VisiblePart> texts() {
        return Stream.concat(parts.stream(), lines.stream().map(VisibleLine::part)).toList();
    }

    /**
     * Says whether the page or one of these things on it is for some players only. Every answer that tells a
     * player so asks here, but about different things: the news about what is new on the page, the list about
     * {@link #everythingOnIt}. So a page whose private part was read long ago is marked in the list, and not as
     * news when everyone gets something new on it.
     *
     * @param onIt who the things are for, among those who have the page
     * @return true if not everyone has the page or all of these things
     */
    boolean isForSome(Stream<JournalAudience> onIt) {
        return audience.isForSome() || onIt.anyMatch(JournalAudience::isForSome);
    }

    /**
     * Collects who the parts, lines and pins are for.
     *
     * @return their audiences
     */
    Stream<JournalAudience> everythingOnIt() {
        return Stream.concat(texts().stream().map(VisiblePart::audience), pins.stream().map(VisiblePin::audience));
    }

    /**
     * Leaves out what {@link VisibleJournal#withoutUnannounced} leaves out.
     *
     * @param liveLineId the ID of the line that is written live, or null
     * @return the page without that line and without its character
     */
    VisiblePage withoutUnannounced(String liveLineId) {
        List<VisibleLine> otherLines = lines.stream().filter(line -> !line.part().id().equals(liveLineId)).toList();
        return new VisiblePage(id, kind, title, summary, picture, sessionNumber, sessionDate, isRunning, null, npc,
                audience, givenAt, version, parts, otherLines, pins, shown, playerIds);
    }

    /**
     * Finds out who reads something on the page now: players who have the page as well. Somebody who runs
     * the campaign for a while keeps what they were given, but doesn't count until they are a player again.
     *
     * @param audience who the thing is for, or the page's own audience
     * @return the players who read it
     */
    JournalAudience readersOf(JournalAudience audience) {
        return audience.among(this.audience).amongPlayers(playerIds);
    }

    /**
     * Makes what an answer says about the session.
     *
     * @return the session, or null if the page isn't about one
     */
    JournalSessionResponse toSession() {
        return kind == JournalPageKind.SESSION
                ? new JournalSessionResponse(sessionNumber, sessionDate, isRunning)
                : null;
    }

    /**
     * Makes just enough to link to the page.
     *
     * @return the reference
     */
    JournalPageRefResponse toRef() {
        return new JournalPageRefResponse(id, kind, title);
    }
}
