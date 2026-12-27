package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.entity.dh.Campaign;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request DTO for updating a campaign's Fear counter.
 * <p>
 * Fear is a shared resource. The value is absolute (not a delta)
 * and must fall within the Daggerheart range of 0 to 12 inclusive.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCampaignFearRequest {

    /**
     * The campaign's new Fear value. Required, and must be between 0 and 12 inclusive.
     */
    @NotNull(message = "Fear is required")
    @Min(value = 0, message = "Fear must be at least 0")
    @Max(value = Campaign.MAX_FEAR, message = "Fear must not exceed 12")
    private Integer fear;
}
