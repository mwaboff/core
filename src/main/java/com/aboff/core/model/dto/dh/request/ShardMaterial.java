package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One line of a CRAFT step's material bill, e.g. "3 gears". Mirrors the {@code material}
 * object in {@code shard.schema.json}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardMaterial {

    @Size(max = 50, message = "material.resource must be at most 50 characters")
    private String resource;

    @NotNull(message = "material.amount is required")
    private Integer amount;

    private String text;
}
