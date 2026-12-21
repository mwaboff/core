package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One printed card from a Feature Actions shard, as needed to resolve it to an existing
 * {@code DomainCard} row and align its features. Mirrors the {@code card} object in
 * {@code shard.schema.json}; fields the import endpoint does not consult (level, domain,
 * recall_cost, subtype, expansion, source_line_range, ...) are ignored on deserialization.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonIgnoreProperties(ignoreUnknown = true)
public class ShardCard {

    /**
     * The card's printed name, in printed casing (e.g. {@code Book of Ava}). Matched against
     * {@code cards.name} case-insensitively and apostrophe-normalized.
     */
    @NotBlank(message = "Card name is required")
    private String name;

    /**
     * The shard's {@code card_type} value, e.g. {@code DOMAIN}. This endpoint only supports
     * {@code DOMAIN} -- any other value fails the card with a clear reason rather than being
     * silently skipped or guessed at.
     */
    @NotBlank(message = "Card type is required")
    private String cardType;

    /**
     * Every named feature printed on this card.
     */
    @Valid
    private List<ShardFeature> features;
}
