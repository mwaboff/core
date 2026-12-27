package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalPageKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request for a new page of the journal, which only game masters see at first.
 *
 * @param kind what the page is about
 * @param title its title; required, except on a {@code CHARACTER} page, where the character's name counts
 * @param summary the line under the title
 * @param pictureId a picture of the campaign; required for {@code MAP} and {@code PICTURE}
 * @param sheetId for {@code CHARACTER} the player character, required; for {@code PERSON} an NPC
 * @param session for {@code SESSION} only; without a number the page gets the next one
 * @param parts its parts in order
 */
public record CreateJournalPageRequest(
        @NotNull(message = "Kind is required")
        JournalPageKind kind,
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title,
        @Size(max = 300, message = "Summary must not exceed 300 characters")
        String summary,
        String pictureId,
        Long sheetId,
        @Valid
        JournalSessionRequest session,
        @Size(max = 100, message = "A page must not have more than 100 parts")
        List<@NotNull(message = "Part is required") @Valid Part> parts) {

    /**
     * A part of the new page.
     *
     * @param heading its heading
     * @param text its text as Markdown
     * @param audience who it is for among those who get the page; everyone if left out
     */
    public record Part(
            @Size(max = 200, message = "Heading must not exceed 200 characters")
            String heading,
            @NotNull(message = "Text is required")
            @Size(max = 50000, message = "Text must not exceed 50000 characters")
            String text,
            @Valid
            JournalAudienceDto audience) {
    }
}
