package com.aboff.core.service.dh.journal;

import java.time.LocalDateTime;

/**
 * A line of a session on a {@link VisiblePage}.
 *
 * @param part its text and who it is for; a line has no heading
 * @param at when it was written
 * @param isLive whether it is being written right now, for everyone to read along. Runs out by the clock
 * @param step the number of its last change; 0 in a player's journal
 */
record VisibleLine(VisiblePart part, LocalDateTime at, boolean isLive, int step) {

    /**
     * Makes the line as it is after a change of its text.
     *
     * @param text the new text
     * @param isLive whether it is being written from now on
     * @param step the number of the change
     * @return the line, for the same readers
     */
    VisibleLine with(String text, boolean isLive, int step) {
        return new VisibleLine(
                new VisiblePart(part.id(), part.heading(), text, part.audience(), part.givenAt()), at, isLive, step);
    }

    /**
     * Says whether there is nothing to read.
     *
     * @return true if the text is empty or only spaces
     */
    boolean isBlank() {
        return part.text().isBlank();
    }
}
