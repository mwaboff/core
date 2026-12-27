package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request for a new line of the running session.
 *
 * @param text its text as Markdown; empty only with {@code live}
 * @param audience {@code GM}, or {@code ALL}, which gives the session's page to everyone as well
 * @param live whether everyone reads along while it is written; only with {@code ALL}
 * @param key a name the client makes up for this line, so that sending the request again doesn't write
 *            the line twice
 */
public record CreateJournalLineRequest(
        @NotNull(message = "Text is required")
        @Size(max = 2000, message = "Text must not exceed 2000 characters")
        String text,
        @NotNull(message = "Audience is required")
        @Valid
        JournalAudienceDto audience,
        Boolean live,
        @Size(max = 36, message = "Key must not exceed 36 characters")
        String key) {

    /**
     * Says whether the line is being written.
     *
     * @return true only if the request says so
     */
    public boolean isLive() {
        return Boolean.TRUE.equals(live);
    }
}
