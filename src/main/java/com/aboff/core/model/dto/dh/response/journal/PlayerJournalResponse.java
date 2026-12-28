package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The start of a campaign's journal as one player sees it.
 *
 * @param campaignName the name of the campaign
 * @param revision a new value whenever something the player may see has changed
 * @param pages the pages the player may see: sessions first, the newest on top, then all others by
 *              title
 * @param characters every player character of the campaign, with or without a page
 * @param news what is new to the player, three at most and each page once: first what is for some
 *             players only, then the latest
 * @param lastTime the latest session the player may see, not counting the running one
 * @param table what is on the table, left out if there is nothing
 * @param fear the Fear, left out unless the game master shares it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerJournalResponse(
        String campaignName,
        String revision,
        List<PageEntry> pages,
        List<JournalCharacterResponse> characters,
        List<News> news,
        LastTime lastTime,
        JournalTableNoteResponse table,
        JournalFearResponse fear) {

    /**
     * A page in the list.
     *
     * @param id the ID of the page
     * @param kind what the page is about
     * @param title its title
     * @param summary the line under the title
     * @param picture its picture
     * @param session the session, only on a {@code SESSION} page
     * @param isNew true if the page or something on it is new to the player, otherwise left out
     * @param forYou whether the page or anything on it that this player has is for some players only. Not the same
     *               as in the {@link News}, where it is about what is new
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PageEntry(
            String id,
            JournalPageKind kind,
            String title,
            String summary,
            JournalPictureResponse picture,
            JournalSessionResponse session,
            Boolean isNew,
            boolean forYou) {
    }

    /**
     * Something that is new to the player.
     *
     * @param pageId the ID of the page
     * @param partId the ID of the new part, left out if the whole page is new
     * @param kind what the page is about
     * @param title the title of the page
     * @param heading the heading of the new part
     * @param picture the picture of the page
     * @param forYou whether the page or something new on it is for some players only, this one among them. Not the
     *               same as for a {@link PageEntry}, where it is about everything on the page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record News(
            String pageId,
            String partId,
            JournalPageKind kind,
            String title,
            String heading,
            JournalPictureResponse picture,
            boolean forYou) {
    }

    /**
     * The latest session.
     *
     * @param id the ID of its page
     * @param title the title of the page
     * @param session its number and date
     * @param picture the picture of the page
     * @param excerpt the line under the title, or else the beginning of its text
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LastTime(
            String id,
            String title,
            JournalSessionResponse session,
            JournalPictureResponse picture,
            String excerpt) {
    }
}
