package com.aboff.core.model.dto.dh;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.validator.constraints.UniqueElements;

import java.util.List;

/**
 * What a character has recorded for one action on one of their domain cards. Used by both the
 * character sheet update request and the character sheet response.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionStateDto {

    @NotNull(message = "cardId is required")
    private Long cardId;

    @NotNull(message = "actionId is required")
    private Long actionId;

    /**
     * Uses spent. Null in a request leaves it unchanged.
     */
    @PositiveOrZero(message = "used must be zero or positive")
    private Integer used;

    /**
     * Whether a {@code TOGGLE} action is switched on. Null in a request leaves it unchanged.
     */
    private Boolean active;

    /**
     * The options picked in a {@code ONE_TIME_CHOICE} action, each a {@code choiceOption} of its
     * steps. Null in a request leaves them unchanged; an empty list clears them.
     */
    private List<@NotNull(message = "an option must not be null") String> chosenOptions;

    /**
     * IDs of the character's Experiences that the chosen options apply to. Null in a request leaves
     * them unchanged; an empty list clears them.
     */
    @UniqueElements(message = "experienceIds must all be different")
    private List<@NotNull(message = "an ID must not be null") Long> experienceIds;
}
