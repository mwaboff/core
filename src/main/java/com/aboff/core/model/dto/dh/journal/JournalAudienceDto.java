package com.aboff.core.model.dto.dh.journal;

import com.aboff.core.model.enums.JournalAudienceKind;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * Who a page of the journal, or something on it, is for, as game masters send and read it.
 *
 * @param kind game masters, everyone or some
 * @param userIds the players it is for, only with {@code SOME}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalAudienceDto(
        @NotNull(message = "Audience kind is required") JournalAudienceKind kind,
        List<@NotNull(message = "User ID is required") Long> userIds) {
}
