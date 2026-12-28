package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalRole;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * The little that other pages want to know about a campaign's journal.
 *
 * @param role what the reader is in this journal
 * @param revision a new value whenever something the reader may see has changed
 * @param hasNews whether there is something new for the reader; never for a game master
 * @param table what is on the table, left out if there is nothing
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalStatusResponse(
        JournalRole role,
        String revision,
        boolean hasNews,
        JournalTableNoteResponse table) {
}
