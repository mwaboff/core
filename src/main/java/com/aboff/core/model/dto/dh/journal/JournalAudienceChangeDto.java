package com.aboff.core.model.dto.dh.journal;

import com.aboff.core.model.enums.JournalItemType;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Whose audience a change on one page of the journal changed, and how. Sent back as it is, it undoes
 * the change. Both lists are empty if nothing changed.
 *
 * @param now the things whose audience changed, as they are now
 * @param before the same things as they were
 * @param state stands for the whole page right after the change, so that undoing notices what has
 *              changed since. Opaque
 * @param readers stands for who reads the page and its parts right after the change. Opaque, and not
 *                needed for undoing
 */
public record JournalAudienceChangeDto(
        @NotNull(message = "now is required") List<@NotNull(message = "must not be null") @Valid Item> now,
        @NotNull(message = "before is required") List<@NotNull(message = "must not be null") @Valid Item> before,
        String state,
        String readers) {

    /**
     * A thing in the journal and who it is for.
     *
     * @param type what it is
     * @param id its ID
     * @param audience who it is for
     * @param stamp in {@code now}: the new one of the thing, as a page has it. Left out if the thing had
     *              changed since the author saw it
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Item(
            @NotNull(message = "Type is required") JournalItemType type,
            @NotNull(message = "ID is required") String id,
            @NotNull(message = "Audience is required") @Valid JournalAudienceDto audience,
            String stamp) {
    }
}
