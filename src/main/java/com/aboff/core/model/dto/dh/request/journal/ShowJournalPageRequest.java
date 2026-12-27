package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.NotNull;

/**
 * Request for putting a page of the journal on the table.
 *
 * @param pageId the ID of the page
 * @param share whether to give the page to everyone, if not everyone has it
 */
public record ShowJournalPageRequest(
        @NotNull(message = "Page ID is required") String pageId,
        Boolean share) {

    /**
     * Says whether everyone may get the page for this.
     *
     * @return true only if the request says so
     */
    public boolean sharesPage() {
        return Boolean.TRUE.equals(share);
    }
}
