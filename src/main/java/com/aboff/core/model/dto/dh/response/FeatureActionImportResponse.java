package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result of {@code POST /api/dh/feature-actions/import}. In a dry run it describes what a real
 * run would do.
 * <p>
 * A card that fails changes nothing and does not stop the others; {@link #failures} lists every
 * one of them.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionImportResponse {

    /** The request's {@code batchId}. */
    private String batchId;

    /** True if nothing was written. */
    private boolean dryRun;

    /** Cards in the request. */
    private int cardsInBatch;

    /** Cards whose actions were written. */
    private int cardsMatched;

    /** Cards that were not written; see {@link #failures} for why. */
    private int cardsFailed;

    /** Features whose actions were written. */
    private int featuresWritten;

    /** Existing actions that kept their ID, and with it what characters have saved for them. */
    private int actionsKept;

    /** New actions. */
    private int actionsAdded;

    /** Existing actions that were deleted, along with what characters have saved for them. */
    private int actionsRemoved;

    /** Name of every card that was written, as sent. */
    private List<String> matchedCardNames;

    /** Every card that was not written, and why. */
    private List<FeatureActionImportFailure> failures;
}
