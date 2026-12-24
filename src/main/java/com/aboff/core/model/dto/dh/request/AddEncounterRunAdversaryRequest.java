package com.aboff.core.model.dto.dh.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for adding reinforcements to a fight already started: one adversary, once or
 * several times. The saved encounter is not changed.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddEncounterRunAdversaryRequest {

    @NotNull(message = "Adversary ID is required")
    private Long adversaryId;

    /**
     * How many to add; one when absent. The limit is the largest party size, so that a whole group
     * of Minions can be added at once.
     */
    @Min(value = 1, message = "Count must be at least 1")
    @Max(value = 12, message = "Count must not exceed 12")
    private Integer count;

    /** GM nickname, given to every instance added by this request. */
    @Size(max = 100, message = "Label must not exceed 100 characters")
    private String label;

    /** Retier target (1-4), as on an encounter's adversary. */
    @Min(value = 1, message = "Tier override must be at least 1")
    @Max(value = 4, message = "Tier override must not exceed 4")
    private Integer tierOverride;
}
