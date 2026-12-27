package com.aboff.core.service.dh.journal;

import java.time.LocalDateTime;

/**
 * What is on the table.
 *
 * @param pageId the ID of a page of the same {@link VisibleJournal}
 * @param since when it was put there
 */
record VisibleTable(String pageId, LocalDateTime since) {
}
