package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;

/**
 * What was just put on the table.
 *
 * @param table what is on it now
 * @param change who sees the page now that didn't see it before, for showing and undoing it
 */
public record GmJournalShownResponse(JournalTableNoteResponse table, JournalAudienceChangeDto change) {
}
