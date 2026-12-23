package com.aboff.core.model.dto.dh.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request body for {@code POST /api/dh/feature-actions/import}: the actions of a batch of
 * existing domain cards.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionImportRequest {

    /**
     * A name for the batch, echoed back in the response. Not otherwise used.
     */
    private String batchId;

    @NotEmpty(message = "at least one card is required")
    @Valid
    private List<@NotNull(message = "must not be null") Card> cards;

    /**
     * An existing domain card, found by name.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Card {

        @NotBlank(message = "Card name is required")
        private String name;

        @NotEmpty(message = "a card needs at least one feature")
        @Valid
        private List<@NotNull(message = "must not be null") CardFeature> features;
    }

    /**
     * An existing feature of the card, found by description because most of these features have
     * no name.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CardFeature {

        @NotBlank(message = "Feature description is required")
        private String description;

        /**
         * The feature's complete list of actions, in display order. An empty list removes every
         * action the feature has.
         */
        @NotNull(message = "actions is required")
        @Valid
        private List<@NotNull(message = "must not be null") FeatureActionInput> actions;
    }
}
