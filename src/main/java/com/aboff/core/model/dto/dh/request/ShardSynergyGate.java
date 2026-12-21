package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A loadout-composition precondition, e.g. Arcana-Touched's {@code 4+ Arcana cards in your
 * loadout}. Mirrors the {@code synergy_gate} object in {@code shard.schema.json}.
 * <p>
 * {@link #domain} is the shard's SCREAMING_SNAKE_CASE domain vocabulary value (e.g.
 * {@code ARCANA}), resolved at import time against {@code domains.name} (title case, e.g.
 * {@code Arcana}) case-insensitively -- there is no backend {@code Domain} enum to deserialize
 * straight into.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardSynergyGate {

    @NotBlank(message = "synergy_gate.domain is required")
    private String domain;

    @NotNull(message = "synergy_gate.min_count is required")
    private Integer minCount;
}
