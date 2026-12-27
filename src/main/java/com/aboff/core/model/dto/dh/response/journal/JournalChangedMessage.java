package com.aboff.core.model.dto.dh.response.journal;

/**
 * Tells a reader over the live connection that something they may see has changed.
 *
 * @param revision the new value, the same as in {@link JournalStatusResponse}
 */
public record JournalChangedMessage(String revision) {
}
