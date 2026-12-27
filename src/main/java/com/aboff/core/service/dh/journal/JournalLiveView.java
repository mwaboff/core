package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalChangedMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalLineMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import com.aboff.core.service.live.LiveView;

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
record JournalLiveView(boolean isPlayer, String revision, String announcedRevision, String liveLineId,
                       Set<String> mapIds) implements LiveView {

    private record Known(String announcedRevision, String liveLineId) {
    }

    @Override
    public Object known() {
        return new Known(announcedRevision, liveLineId);
    }

    @Override
    public Object message() {
        return new JournalChangedMessage(revision);
    }

    /** Game masters don't get the line: one of them is typing it. */
    @Override
    public boolean allows(Object data) {
        return switch (data) {
            case JournalLineMessage line -> isPlayer && line.lineId().equals(liveLineId);
            case JournalPingMessage ping -> mapIds.contains(ping.pageId());
            default -> false;
        };
    }
}
