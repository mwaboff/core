package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One card the feature action import refused to write, and why. Nothing is guessed: a card or
 * feature that does not match exactly one existing row is reported here instead.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionImportFailure {

    /** The card's name, as sent. */
    private String cardName;

    /** Plain-English reason this card was not written. */
    private String reason;
}
