package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;

/**
 * A line that was just written.
 *
 * @param line the line
 * @param change who sees something now that they didn't see before, for showing and undoing it
 */
public record GmJournalNewLineResponse(GmJournalPageResponse.Line line, JournalAudienceChangeDto change) {
}
