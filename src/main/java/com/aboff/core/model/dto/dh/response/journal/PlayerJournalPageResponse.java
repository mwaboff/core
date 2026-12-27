package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.List;

/**
 * A page of the journal as one player sees it.
 *
 * @param id the ID of the page
 * @param kind what the page is about
 * @param title its title
 * @param summary the line under the title
 * @param picture its picture
 * @param session the session, only on a {@code SESSION} page
 * @param character the player character, only on a {@code CHARACTER} page
 * @param forYou whether the page is for some players only, this one among them
 * @param parts the parts the player may see, in order
 * @param lines the lines of the session the player may see, the oldest first
 * @param mentionedIn the other pages with a link to this one that the player may see, left out on the table
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerJournalPageResponse(
        String id,
        JournalPageKind kind,
        String title,
        String summary,
        JournalPictureResponse picture,
        JournalSessionResponse session,
        JournalCharacterResponse character,
        boolean forYou,
        List<Part> parts,
        List<Line> lines,
        List<JournalPageRefResponse> mentionedIn) {

    /**
     * A part of the page.
     *
     * @param id the ID of the part
     * @param heading its heading
     * @param text its text as Markdown, to be escaped when shown
     * @param forYou whether the part is for some of the page's readers only, this one among them
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Part(String id, String heading, String text, boolean forYou) {
    }

    /**
     * A line of the session, written while it was played.
     *
     * @param id the ID of the line
     * @param text its text as Markdown, to be escaped when shown
     * @param at when it was written
     * @param live true while it is being written, otherwise left out
     * @param forYou whether the line is for some of the page's readers only, this one among them
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(String id, String text, LocalDateTime at, Boolean live, boolean forYou) {
    }
}
