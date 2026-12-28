package com.aboff.core.model.dto.dh.response.journal;

/**
 * The text of a line that all players read while it is written, for the live connection.
 *
 * @param pageId the page of the running session
 * @param lineId the line
 * @param text all of its text so far, with the words of links only
 * @param live false with the last text, after which it is an ordinary line
 */
public record JournalLineMessage(String pageId, String lineId, String text, boolean live) {
}
