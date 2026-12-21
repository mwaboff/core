package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request body for {@code POST /api/dh/feature-actions/import}: the raw payload of ONE encoded
 * shard from the Feature Actions extraction pipeline ({@code .research/feature-actions/shards/}).
 * <p>
 * Mirrors only the subset of {@code shard.schema.json} the import endpoint needs to attach
 * actions to existing {@code features} rows -- card identity and its features. Shard-level
 * bookkeeping fields the linter already validated upstream (contract_version, source_file,
 * source_line_range, expected_count/actual_count, anomalies) are intentionally not modelled
 * here and are ignored on deserialization.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class FeatureActionShardImportRequest {

    /**
     * The batch identifier, e.g. {@code DOM-01}. Carried through into the response purely for
     * traceability -- the import does not branch on it.
     */
    private String batchId;

    /**
     * Every card, in shard order, to attempt to match and import.
     */
    @NotEmpty(message = "Shard must contain at least one card")
    @Valid
    private List<ShardCard> cards;
}
