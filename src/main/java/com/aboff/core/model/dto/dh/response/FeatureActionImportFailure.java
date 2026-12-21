package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One card from a Feature Actions shard that the import endpoint refused to write, and why.
 * Refusal is the fail-loud, no-partial-write behavior chosen for this endpoint (D25): a card
 * whose name does not resolve to exactly one row, or whose features cannot each align
 * unambiguously to exactly one DB feature row, is reported here instead of guessed at.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionImportFailure {

    /** The card's printed name, as it appears in the shard. */
    private String cardName;

    /** Plain-English reason this card was not written. */
    private String reason;
}
