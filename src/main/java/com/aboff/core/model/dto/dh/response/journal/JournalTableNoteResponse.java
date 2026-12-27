package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * Says what is on the table.
 *
 * @param pageId the ID of the page
 * @param kind what the page is about
 * @param title its title
 * @param picture its picture
 * @param since when it was put there; a new time whenever the game master shows it again
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalTableNoteResponse(
        String pageId,
        JournalPageKind kind,
        String title,
        JournalPictureResponse picture,
        LocalDateTime since) {
}
