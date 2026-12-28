package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A page that a player's search found.
 *
 * @param pageId the ID of the page
 * @param partId the ID of the part with the words, if they stand in one
 * @param kind what the page is about
 * @param title its title
 * @param picture the picture of the page
 * @param snippet plain text around the first of the words; the summary, if there is one, when the
 *                title alone has them all
 * @param forYou whether the page, or the part, line or pin with the words, is for some players only
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerJournalHitResponse(
        String pageId,
        String partId,
        JournalPageKind kind,
        String title,
        JournalPictureResponse picture,
        String snippet,
        boolean forYou) {
}
