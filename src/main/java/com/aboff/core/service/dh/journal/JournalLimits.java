package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;

/**
 * Limits for a whole campaign or session. Those for a single text stand on the requests.
 */
final class JournalLimits {

    static final int PAGES = 1_000;

    /** Lines in one session. */
    static final int LINES = 1_000;

    /** Characters in all headings and texts. {@link JournalVisibility} loads them all for each answer. */
    static final int TEXT = 2_000_000;

    private JournalLimits() {
        // Utility class — prevent instantiation.
    }

    /**
     * Refuses a change that made the journal too long.
     *
     * @param characters the characters the campaign has after the change
     * @param field the field of the request with the text, for the error
     * @throws InvalidFieldException if there are more than {@link #TEXT}
     */
    static void checkText(long characters, String field) {
        if (characters > TEXT) {
            throw new InvalidFieldException(field, "The journal is full: %d characters".formatted(TEXT));
        }
    }
}
