package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.LocalDate;

/**
 * The session a page of the journal is about.
 *
 * @param number its number
 * @param date the day it was played
 */
public record JournalSessionRequest(
        @Min(value = 0, message = "Session number must not be negative")
        @Max(value = 9999, message = "Session number must not exceed 9999")
        Integer number,
        LocalDate date) {
}
