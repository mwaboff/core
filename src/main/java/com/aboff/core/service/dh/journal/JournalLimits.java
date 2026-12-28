package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;

/**
 * Limits for a whole campaign, session or map. Those for a single text stand on the requests.
 */
final class JournalLimits {

    static final int PAGES = 1_000;

    /** Lines in one session. */
    static final int LINES = 1_000;

    /** Pins on one map. */
    static final int PINS = 200;

    /** Characters in all headings and texts. {@link JournalVisibility} loads them all for each answer. */
    static final int TEXT = 2_000_000;

    /** Bytes of the large file of a picture. The server refuses longer requests itself, see application.yaml. */
    static final int PICTURE_BYTES = 4 * 1024 * 1024;

    static final int SMALL_PICTURE_BYTES = 200 * 1024;

    /** Pixels of the longer side. */
    static final int PICTURE_SIDE = 4_000;

    static final int SMALL_PICTURE_SIDE = 400;

    /** Pictures in one campaign. Tiny files take more of the disk than their size says. */
    static final int PICTURES = 2_000;

    /** Bytes of all pictures of one campaign. */
    static final long PICTURES_BYTES = 200L * 1024 * 1024;

    /** Bytes of the pictures of all campaigns. */
    static final long ALL_PICTURES_BYTES = 2L * 1024 * 1024 * 1024;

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
