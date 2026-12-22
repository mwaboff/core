package com.aboff.core.model.dto.dh.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO representing one domain a character can take cards from during a level-up.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DomainAccessResponse {

    /**
     * The domain ID.
     */
    private Long domainId;

    /**
     * The highest card level the character may take from this domain at the level being reached.
     * Half that level, rounded up, for a domain gained by multiclassing.
     */
    private int maxLevel;
}
