package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/**
 * Request for pointing at a spot on a map.
 *
 * @param x the spot from the left, 0 to 1 of the picture's width
 * @param y the spot from the top, 0 to 1 of the picture's height
 */
public record JournalPingRequest(
        @NotNull(message = "x is required")
        @DecimalMin(value = "0", message = "x must be from 0 to 1")
        @DecimalMax(value = "1", message = "x must be from 0 to 1")
        Double x,
        @NotNull(message = "y is required")
        @DecimalMin(value = "0", message = "y must be from 0 to 1")
        @DecimalMax(value = "1", message = "y must be from 0 to 1")
        Double y) {
}
