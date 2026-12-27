package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalPageKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Request to replace the contents of a page of the journal. What is left out is emptied.
 *
 * @param version the version the author started from; an older one than the stored is refused
 * @param kind what the page is about
 * @param title its title; required, except on the page of a character in the campaign
 * @param summary the line under the title
 * @param pictureId a picture of the campaign; required for {@code MAP} and {@code PICTURE}
 * @param sheetId for {@code CHARACTER} a player character, for {@code PERSON} an NPC
 * @param session for {@code SESSION} only
 * @param parts all parts in order; a part of the page that isn't among them is deleted
 * @param readers what the page's last answer said about its readers, as the author saw them. If
 *                they aren't the same any more, the change is refused. Left out: not checked
 */
public record UpdateJournalPageRequest(
        @NotNull(message = "Version is required")
        Integer version,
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
        @NotNull(message = "Parts are required")
        @Size(max = 100, message = "A page must not have more than 100 parts")
        List<@NotNull(message = "Part is required") @Valid Part> parts,
        String readers) {

    /**
     * A part of the page.
     *
     * @param id the ID of a part that is on the page, left out for a new one
     * @param heading its heading
     * @param text its text as Markdown
     * @param audience who it is for, only if the author chose that; otherwise an old part keeps its
     *                 audience, and a new one is for everyone who has the page if the page is hidden,
     *                 and hidden if it isn't
     * @param likePart for a new part: the ID of a part on the page, whose audience it gets
     */
    public record Part(
            String id,
            @Size(max = 200, message = "Heading must not exceed 200 characters")
            String heading,
            @NotNull(message = "Text is required")
            @Size(max = 50000, message = "Text must not exceed 50000 characters")
            String text,
            @Valid
            JournalAudienceDto audience,
            String likePart) {
    }
}
