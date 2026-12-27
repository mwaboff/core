package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The start of a campaign's journal for its game masters.
 *
 * @param campaignName the name of the campaign
 * @param revision a new value whenever something in this answer or on one of the pages has changed
 * @param isEnded whether the campaign has ended, so that nothing can be changed
 * @param pages all pages: sessions first, the newest on top, then all others by title
 * @param characters every player character of the campaign, each with the ID of its page if it has one
 * @param npcs the NPCs of the campaign
 * @param players everyone a page can be for by name
 * @param nextSessionNumber the number a new session gets if it is made without one
 * @param table what is on the table, left out if there is nothing
 * @param fear the Fear, and whether players see it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GmJournalResponse(
        String campaignName,
        String revision,
        boolean isEnded,
        List<PageEntry> pages,
        List<JournalCharacterResponse> characters,
        List<JournalNpcResponse> npcs,
        List<Player> players,
        int nextSessionNumber,
        JournalTableNoteResponse table,
        GmJournalFearResponse fear) {

    /**
     * A page in the list.
     *
     * @param id the ID of the page
     * @param kind what the page is about
     * @param title its title
     * @param summary the line under the title
     * @param picture its picture
     * @param session the session, only on a {@code SESSION} page
     * @param npc the NPC, only on a {@code PERSON} page
     * @param audience who the page is for
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PageEntry(
            String id,
            JournalPageKind kind,
            String title,
            String summary,
            JournalPictureResponse picture,
            JournalSessionResponse session,
            JournalNpcResponse npc,
            JournalAudienceDto audience) {
    }

    /**
     * A player of the campaign.
     *
     * @param userId the ID of the user
     * @param name the user name
     * @param characterNames the names of their characters in the campaign
     */
    public record Player(Long userId, String name, List<String> characterNames) {
    }
}
