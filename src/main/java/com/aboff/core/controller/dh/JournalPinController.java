package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.journal.JournalPinRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.service.dh.journal.JournalPinService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for the pins on the maps of a campaign's journal. Who a pin is for is changed where
 * all audiences are, in {@link JournalAudienceController}.
 * <p>
 * Only for the campaign's creator and game masters; everybody else gets a 404. Enforced in the
 * service layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal/gm")
@RequiredArgsConstructor
public class JournalPinController {

    private final JournalPinService journalPinService;

    /**
     * Sets a pin that only game masters see at first.
     *
     * @param campaignId The campaign ID
     * @param mapId The page ID of the map
     * @param request The pin
     * @param authentication The authenticated user
     * @return The pin as stored
     */
    @PostMapping("/pages/{mapId}/pins")
    public ResponseEntity<GmJournalPageResponse.Pin> addPin(
            @PathVariable Long campaignId,
            @PathVariable String mapId,
            @Valid @RequestBody JournalPinRequest request,
            Authentication authentication) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(journalPinService.addPin(campaignId, mapId, request, authentication));
    }

    /**
     * Replaces a pin. Who it is for stays as it is.
     *
     * @param campaignId The campaign ID
     * @param pinId The pin ID
     * @param request All about the pin
     * @param authentication The authenticated user
     * @return The pin as stored
     */
    @PutMapping("/pins/{pinId}")
    public ResponseEntity<GmJournalPageResponse.Pin> updatePin(
            @PathVariable Long campaignId,
            @PathVariable String pinId,
            @Valid @RequestBody JournalPinRequest request,
            Authentication authentication) {

        return ResponseEntity.ok(journalPinService.updatePin(campaignId, pinId, request, authentication));
    }

    /**
     * Deletes a pin for good.
     *
     * @param campaignId The campaign ID
     * @param pinId The pin ID
     * @param authentication The authenticated user
     * @return An empty 204 response
     */
    @DeleteMapping("/pins/{pinId}")
    public ResponseEntity<Void> deletePin(
            @PathVariable Long campaignId,
            @PathVariable String pinId,
            Authentication authentication) {

        journalPinService.deletePin(campaignId, pinId, authentication);
        return ResponseEntity.noContent().build();
    }
}
