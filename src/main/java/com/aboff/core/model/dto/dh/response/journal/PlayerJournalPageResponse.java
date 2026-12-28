package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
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
 * @param pins the pins on a map the player may see, from top to bottom
 * @param pictures the pictures in the texts of the parts and lines, each once, in the order of the texts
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
        List<Pin> pins,
        List<JournalTextPictureResponse> pictures,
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

    /**
     * A pin on a map.
     *
     * @param id the ID of the pin
     * @param x its place from the left, 0 to 1 of the picture's width
     * @param y its place from the top, 0 to 1 of the picture's height
     * @param label its name
     * @param sign what it looks like
     * @param forYou whether the pin is for some of the map's readers only, this one among them
     * @param link the page it leads to, left out if the player may not see that page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Pin(String id, double x, double y, String label, JournalPinSign sign, boolean forYou, PinLink link) {
    }

    /**
     * The page a pin leads to, with enough of it to show beside the pin.
     *
     * @param id the ID of the page
     * @param kind what the page is about
     * @param title its title
     * @param summary the line under the title
     * @param picture its picture
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PinLink(String id, JournalPageKind kind, String title, String summary, JournalPictureResponse picture) {
    }
}
