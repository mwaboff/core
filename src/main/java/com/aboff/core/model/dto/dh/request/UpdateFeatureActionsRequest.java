package com.aboff.core.model.dto.dh.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Request body for {@code PUT /api/dh/features/{featureId}/actions}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateFeatureActionsRequest {

    /**
     * The feature's complete list of actions, in display order. An empty list removes every
     * action the feature has.
     */
    @NotNull(message = "actions is required")
    @Valid
    private List<@NotNull(message = "must not be null") FeatureActionInput> actions;
}
