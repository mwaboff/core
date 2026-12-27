package com.aboff.core.service.dh.journal;

/**
 * A part of a {@link VisiblePage}.
 *
 * @param id the ID of the part
 * @param heading its heading, or null
 * @param text its Markdown; in a player's journal without the references they may not see
 * @param audience who the part is for, among those who have the page
 */
record VisiblePart(String id, String heading, String text, JournalAudience audience) {
}
