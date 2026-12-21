package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Result of {@code POST /api/dh/feature-actions/import}: a full accounting of one shard import
 * attempt, whether {@code dryRun} actually wrote anything or only computed the diff.
 * <p>
 * Per-card and per-feature failures never abort the batch -- every other card in the shard is
 * still attempted, matching the house bulk-endpoint convention (see
 * {@code AdminController#updateContentSrd}'s unknown-ids handling). {@link #failures} is the
 * complete record of what did not import and why.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionImportResponse {

    /** The shard's {@code batch_id}, e.g. {@code DOM-01}, echoed back for traceability. */
    private String batchId;

    /** True if nothing was written -- the response describes what WOULD happen. */
    private boolean dryRun;

    /** Total cards present in the shard payload. */
    private int cardsInShard;

    /** Cards that resolved to exactly one DB card and had every feature align unambiguously. */
    private int cardsMatched;

    /** Cards that did not import; see {@link #failures} for why. */
    private int cardsFailed;

    /** Feature rows whose action set was (or, in a dry run, would be) replaced. */
    private int featuresWritten;

    /** {@code feature_actions} rows written across all matched cards. */
    private int actionsWritten;

    /** {@code feature_action_steps} rows written across all matched cards. */
    private int stepsWritten;

    /** {@code feature_action_step_materials} rows written across all matched cards. */
    private int materialsWritten;

    /** Printed names of every card that matched and imported cleanly. */
    private List<String> matchedCardNames;

    /** Every card that failed to import, with the specific reason it was refused. */
    private List<FeatureActionImportFailure> failures;
}
