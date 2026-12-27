package com.aboff.core.model.dto.dh.response.journal;

/**
 * The campaign's Fear for game masters.
 *
 * @param value how much there is
 * @param max the most there can be
 * @param shared whether players see it
 */
public record GmJournalFearResponse(int value, int max, boolean shared) {
}
