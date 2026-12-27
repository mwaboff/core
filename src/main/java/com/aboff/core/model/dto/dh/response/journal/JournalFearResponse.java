package com.aboff.core.model.dto.dh.response.journal;

/**
 * The campaign's Fear, for players only while the game master shares it.
 *
 * @param value how much there is
 * @param max the most there can be
 */
public record JournalFearResponse(int value, int max) {
}
