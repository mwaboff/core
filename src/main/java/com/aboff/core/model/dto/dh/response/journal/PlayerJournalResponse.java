package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The start of a campaign's journal as one player sees it.
 *
 * @param campaignName the name of the campaign
 * @param pages the pages the player may see: sessions first, the newest on top, then all others by
 *              title
 * @param characters every player character of the campaign, with or without a page
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerJournalResponse(
        String campaignName,
        List<PageEntry> pages,
        List<JournalCharacterResponse> characters) {

    /**
     * A page in the list.
     *
     * @param id the ID of the page
     * @param kind what the page is about
     * @param title its title
     * @param summary the line under the title
     * @param session the session, only on a {@code SESSION} page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PageEntry(
            String id,
            JournalPageKind kind,
            String title,
            String summary,
            JournalSessionResponse session) {
    }
}
