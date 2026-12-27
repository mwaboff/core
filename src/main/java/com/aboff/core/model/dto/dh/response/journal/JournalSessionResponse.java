package com.aboff.core.model.dto.dh.response.journal;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;

/**
 * The session a page of the journal is about.
 *
 * @param number its number, if it has one
 * @param date the day it was played, if known
 * @param running whether it is being played now
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalSessionResponse(Integer number, LocalDate date, boolean running) {
}
