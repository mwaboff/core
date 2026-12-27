package com.aboff.core.service.dh.journal;

import java.util.Objects;
import java.util.Set;

/**
 * What a live connection has to know about its reader and their journal.
 *
 * @param isPlayer false for a game master
 * @param revision the revision, the same as in the journal's status
 * @param announcedRevision the revision of {@link VisibleJournal#withoutUnannounced}. It and the live
 *                          line decide whether there is something new to tell
 * @param liveLineId the line that is written live, or null. It is for everyone, so all may know its ID
 * @param mapIds the maps the reader may see
 */
record JournalStreamState(boolean isPlayer, String revision, String announcedRevision, String liveLineId,
                          Set<String> mapIds) {

    /**
     * Compares two states as their reader is told of them.
     *
     * @param earlier what the reader knows, null at the beginning
     * @return true if there is something new that isn't told in another way
     */
    boolean isNewSince(JournalStreamState earlier) {
        return earlier == null
                || !announcedRevision.equals(earlier.announcedRevision)
                || !Objects.equals(liveLineId, earlier.liveLineId);
    }
}
