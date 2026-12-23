package com.aboff.core.model.dto.dh.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request payload for putting a condition on an adversary in a fight: one from the catalogue, or a
 * name of the GM's own.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AddEncounterRunConditionRequest {

    /** ID of a condition in the catalogue. */
    private Long conditionId;

    /** The condition's name, for one that is not in the catalogue. */
    @Size(max = 100, message = "Name must not exceed 100 characters")
    private String name;

    /**
     * @return false if the request names no condition, or two. A name with nothing to see in it, such
     *         as only spaces, does not count.
     */
    @JsonIgnore
    @AssertTrue(message = "Send either a conditionId or a name")
    public boolean isOneCondition() {
        return (conditionId != null) != (name != null && !name.matches("[\\p{Z}\\p{Cc}\\p{Cf}\\p{Cs}]*"));
    }
}
