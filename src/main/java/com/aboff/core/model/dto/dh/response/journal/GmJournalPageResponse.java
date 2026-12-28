package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;
import java.util.List;

/**
 * A page of the journal for game masters, with everything on it and who it is for.
 *
 * @param id the ID of the page
 * @param version to be sent back when the page is saved
 * @param kind what the page is about
 * @param title its title
 * @param summary the line under the title
 * @param picture its picture
 * @param session the session, only on a {@code SESSION} page
 * @param character the player character, only on a {@code CHARACTER} page
 * @param npc the NPC, only on a {@code PERSON} page
 * @param audience who the page is for
 * @param readers stands for who reads the page and its parts, to be sent back with new texts. Opaque
 * @param stamp stands for the title, the summary, the picture and the audience, to be sent back when something
 *              is given to players. Opaque, and never for players
 * @param parts all parts in order
 * @param lines all lines of the session, the oldest first
 * @param pins all pins on a map, from top to bottom
 * @param pictures the pictures in the texts of the parts and lines, each once, in the order of the texts
 * @param shown the pages that were on the table while the session ran, only on a {@code SESSION} page
 * @param mentionedIn the other pages with a link to this one
 * @param change the parts whose audience a save has changed, only in the answer to it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GmJournalPageResponse(
        String id,
        Integer version,
        JournalPageKind kind,
        String title,
        String summary,
        JournalPictureResponse picture,
        JournalSessionResponse session,
        JournalCharacterResponse character,
        JournalNpcResponse npc,
        JournalAudienceDto audience,
        String readers,
        String stamp,
        List<Part> parts,
        List<Line> lines,
        List<Pin> pins,
        List<JournalTextPictureResponse> pictures,
        List<JournalPageRefResponse> shown,
        List<JournalPageRefResponse> mentionedIn,
        JournalAudienceChangeDto change) {

    /**
     * A part of the page.
     *
     * @param id the ID of the part
     * @param heading its heading
     * @param text its text as typed, to be escaped when shown
     * @param audience who the part is for among those who have the page
     * @param stamp stands for the texts and the audience, as that of the page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Part(String id, String heading, String text, JournalAudienceDto audience, String stamp) {
    }

    /**
     * A line of the session, written while it was played.
     *
     * @param id the ID of the line
     * @param text its text as typed, to be escaped when shown
     * @param at when it was written
     * @param live true while it is being written, otherwise left out
     * @param step the number of its last change, to count on from
     * @param audience who the line is for among those who have the page
     * @param readers stands for who reads the line, to be sent back with a new text. Opaque
     * @param stamp stands for the text and the audience, as that of the page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Line(String id, String text, LocalDateTime at, Boolean live, int step, JournalAudienceDto audience,
                       String readers, String stamp) {
    }

    /**
     * A pin on a map.
     *
     * @param id the ID of the pin
     * @param x its place from the left, 0 to 1 of the picture's width
     * @param y its place from the top, 0 to 1 of the picture's height
     * @param label its name
     * @param sign what it looks like
     * @param link the page it leads to
     * @param audience who the pin is for among those who have the map
     * @param readers stands for who reads the pin, to be sent back with a change of the pin. Opaque
     * @param stamp stands for the name, the link and the audience, as that of the page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Pin(String id, double x, double y, String label, JournalPinSign sign, JournalPageRefResponse link,
                      JournalAudienceDto audience, String readers, String stamp) {
    }
}
