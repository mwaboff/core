package com.aboff.core.service.dh.journal;

import java.time.LocalDateTime;

/**
 * A part of a {@link VisiblePage}, or the text of a {@link VisibleLine}.
 *
 * @param id the ID of the part
 * @param heading its heading, or null
 * @param text its Markdown; in a player's journal without the references they may not see
 * @param audience who the part is for, among those who have the page
 * @param givenAt when a player was given the part; for a game master it says nothing. Never sent
 */
record VisiblePart(String id, String heading, String text, JournalAudience audience, LocalDateTime givenAt) {
}
