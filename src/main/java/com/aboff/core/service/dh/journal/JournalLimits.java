package com.aboff.core.service.dh.journal;

/**
 * Limits for a whole campaign. Those for a single text stand on the requests.
 */
final class JournalLimits {

    static final int PAGES = 1_000;

    /** Characters in all headings and texts. {@link JournalVisibility} loads them all for each answer. */
    static final int TEXT = 2_000_000;

    private JournalLimits() {
        // Constants only — prevent instantiation.
    }
}
