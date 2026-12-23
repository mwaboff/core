package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Every action of one feature, with the admin-only fields. Can be sent back as an
 * {@code UpdateFeatureActionsRequest}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeatureActionsResponse {

    /** The feature's actions, in display order. */
    private List<FeatureActionResponse> actions;
}
