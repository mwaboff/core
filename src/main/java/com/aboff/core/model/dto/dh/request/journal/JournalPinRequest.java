package com.aboff.core.model.dto.dh.request.journal;

import com.aboff.core.model.enums.JournalPinSign;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request for a pin on a map: a new one, or everything about one that is there.
 *
 * @param x its place from the left, 0 to 1 of the picture's width
 * @param y its place from the top, 0 to 1 of the picture's height
 * @param label its name
 * @param sign what it looks like, a star if left out
 * @param linkPageId the page of the same campaign it leads to
 * @param readers what the last answer said about the pin's readers, as the author saw them. If they
 *                aren't the same any more, the change is refused. Left out: not checked.
 *                Says nothing for a new pin, which only game masters see
 */
public record JournalPinRequest(
        @NotNull(message = "x is required")
        @DecimalMin(value = "0", message = "x must be from 0 to 1")
        @DecimalMax(value = "1", message = "x must be from 0 to 1")
        Double x,
        @NotNull(message = "y is required")
        @DecimalMin(value = "0", message = "y must be from 0 to 1")
        @DecimalMax(value = "1", message = "y must be from 0 to 1")
        Double y,
        @Size(max = 80, message = "Label must not exceed 80 characters")
        String label,
        JournalPinSign sign,
        String linkPageId,
        String readers) {
}
