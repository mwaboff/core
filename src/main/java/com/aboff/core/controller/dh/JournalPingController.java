package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.journal.JournalPingRequest;
import com.aboff.core.service.dh.journal.JournalPingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for pointing at a spot on a map of a campaign's journal, for its players and game
 * masters alike.
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalPingController {

    private final JournalPingService journalPingService;

    /**
     * Shows a spot to everyone who sees the map and is connected right now.
     *
     * @param campaignId The campaign ID
     * @param mapId The page ID of the map
     * @param request The spot
     * @param authentication The authenticated user
     * @return An empty 204 response, also if the ping is dropped because there were too many
     */
    @PostMapping("/pages/{mapId}/pings")
    public ResponseEntity<Void> ping(
            @PathVariable Long campaignId,
            @PathVariable String mapId,
            @Valid @RequestBody JournalPingRequest request,
            Authentication authentication) {

        journalPingService.ping(campaignId, mapId, request, authentication);
        return ResponseEntity.noContent().build();
    }
}
