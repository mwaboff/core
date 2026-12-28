package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalItemType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * Request for changing who a page of the journal, or something on it, is for.
 *
 * @param type what it is
 * @param id its ID
 * @param audience who it is for from now on
 * @param openPage whether those who get something on a page get the page too, if they don't have it.
 *                 Everything else on the page stays closed to them. False if left out; makes no
 *                 difference for a page
 * @param readers what the page's last answer said about its readers, as the author saw them. If
 *                they aren't the same any more, the change is refused. Left out: not checked. Not
 *                needed with {@code seen}
 * @param seen the stamps of the page and the things on it as the author saw them, by their IDs. If
 *             somebody would get something that has another one by now, or none here, the change is
 *             refused. Only that of the page may be missing: if nobody newly gets the page, and for a
 *             line. Left out: not checked, and the answer has no stamps
 */
public record UpdateJournalAudienceRequest(
        @NotNull(message = "Type is required") JournalItemType type,
        @NotNull(message = "ID is required") String id,
        @NotNull(message = "Audience is required") @Valid JournalAudienceDto audience,
        Boolean openPage,
        String readers,
        Map<String, String> seen) {

    /**
     * Says whether the page opens as well.
     *
     * @return true only if asked for
     */
    public boolean opensPage() {
        return Boolean.TRUE.equals(openPage);
    }
}
