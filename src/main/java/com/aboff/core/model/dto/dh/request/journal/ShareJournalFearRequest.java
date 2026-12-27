package com.aboff.core.model.dto.dh.request.journal;

import jakarta.validation.constraints.NotNull;

/**
 * Request for showing the campaign's Fear to its players, or hiding it.
 *
 * @param shared whether players see it
 */
public record ShareJournalFearRequest(@NotNull(message = "Shared is required") Boolean shared) {
}
