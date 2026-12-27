package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request for changing a line of a session.
 *
 * @param text all of its new text as Markdown; empty only with {@code live}
 * @param live whether it is still being written. Keeps a live line live, but doesn't make another one so
 * @param step counts the changes the client sends while one line is written. A request whose number
 *             isn't higher than the last one changes nothing; one without a number always does
 */
public record UpdateJournalLineRequest(
        @NotNull(message = "Text is required")
        @Size(max = 2000, message = "Text must not exceed 2000 characters")
        String text,
        Boolean live,
        Integer step) {

    /**
     * Says whether the line is being written.
     *
     * @return true only if the request says so
     */
    public boolean isLive() {
        return Boolean.TRUE.equals(live);
    }
}
