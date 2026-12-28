package com.aboff.core.model.dto.dh.response.journal;

/**
 * Tells over the live connection that somebody points at a spot on a map.
 *
 * @param pageId the page of the map
 * @param x the spot from the left, 0 to 1
 * @param y the spot from the top, 0 to 1
 * @param name who points: a character, a player or {@code GM}
 */
public record JournalPingMessage(String pageId, double x, double y, String name) {
}
