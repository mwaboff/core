package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request to change what is written about a picture. The picture itself never changes.
 *
 * @param title what it shows, can be empty
 */
public record UpdateJournalPictureRequest(
        @NotNull(message = "Title is required")
        @Size(max = 200, message = "Title must not exceed 200 characters")
        String title) {
}
