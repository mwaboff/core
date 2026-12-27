package com.aboff.core.model.dto.dh.response.journal;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The table, the same for every player.
 *
 * @param page the page on the table with what everyone may see of it, left out if there is none. Doesn't
 *             say where it is mentioned
 * @param lines the last lines of the running session that are for everyone, the oldest first
 * @param pictures the pictures in the texts of these lines; those in the page's texts are with the page
 * @param fear the Fear, left out unless the game master shares it
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalTableResponse(
        PlayerJournalPageResponse page,
        List<PlayerJournalPageResponse.Line> lines,
        List<JournalTextPictureResponse> pictures,
        JournalFearResponse fear) {
}
