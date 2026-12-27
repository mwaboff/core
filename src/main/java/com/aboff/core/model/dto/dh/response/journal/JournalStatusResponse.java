package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalRole;

/**
 * The little that other pages want to know about a campaign's journal.
 *
 * @param role what the reader is in this journal
 * @param revision a new value whenever something the reader may see has changed
 * @param hasNews whether there is something new for the reader; never for a game master
 */
public record JournalStatusResponse(JournalRole role, String revision, boolean hasNews) {
}
