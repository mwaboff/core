package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.NotNull;

import java.util.Map;

/**
 * Request for putting a page of the journal on the table.
 *
 * @param pageId the ID of the page
 * @param share whether to give the page to everyone, if not everyone has it
 * @param readers what the last answer said about the page's readers, as the author saw them. If they
 *                aren't the same any more, the page is neither shared nor shown. Left out: not checked. Not
 *                needed with {@code seen}
 * @param seen with {@code share} the stamps of the page and the things on it as the author saw them, by their
 *             IDs. If somebody would get something that has another one by now, or none here, the page is
 *             neither shared nor shown. Left out: not checked
 */
public record ShowJournalPageRequest(
        @NotNull(message = "Page ID is required") String pageId,
        Boolean share,
        String readers,
        Map<String, String> seen) {

    /**
     * Says whether everyone may get the page for this.
     *
     * @return true only if the request says so
     */
    public boolean sharesPage() {
        return Boolean.TRUE.equals(share);
    }
}
