package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalItemType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Request for changing who a page of the journal, or something on it, is for.
 *
 * @param type what it is
 * @param id its ID
 * @param audience who it is for from now on
 * @param openPage whether those who get something on a page get the page too, if they don't have it.
 *                 Everything else on the page stays closed to them. False if left out; makes no
 *                 difference for a page
 */
public record UpdateJournalAudienceRequest(
        @NotNull(message = "Type is required") JournalItemType type,
        @NotNull(message = "ID is required") String id,
        @NotNull(message = "Audience is required") @Valid JournalAudienceDto audience,
        Boolean openPage) {

    /**
     * Says whether the page opens as well.
     *
     * @return true only if asked for
     */
    public boolean opensPage() {
        return Boolean.TRUE.equals(openPage);
    }
}
