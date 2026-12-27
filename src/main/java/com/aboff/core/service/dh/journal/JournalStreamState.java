package com.aboff.core.service.dh.journal;

/**
 * What a live connection has to know about its reader and their journal.
 *
 * @param isPlayer false for a game master
 * @param revision the revision, the same as in the journal's status
 * @param revisionWithoutTyping the same, but without the text of the line that is written live. Players
 *                              get that text as it is typed. If it counted, the next look would find a
 *                              new revision and let them notice a change that is hidden from them
 */
record JournalStreamState(boolean isPlayer, String revision, String revisionWithoutTyping) {
}
