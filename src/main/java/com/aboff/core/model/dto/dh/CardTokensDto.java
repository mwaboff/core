package com.aboff.core.model.dto.dh;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * How many tokens a character has on one of their domain cards. Used by both the character sheet
 * update request and the character sheet response.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CardTokensDto {

    @NotNull(message = "cardId is required")
    private Long cardId;

    @NotNull(message = "tokens is required")
    @PositiveOrZero(message = "tokens must be zero or positive")
    @Max(value = 99, message = "tokens must not exceed 99")
    private Integer tokens;
}
