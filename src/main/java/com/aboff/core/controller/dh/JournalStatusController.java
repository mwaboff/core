package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.response.journal.JournalStatusResponse;
import com.aboff.core.service.dh.journal.JournalStatusService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for the state of a campaign's journal, for its players and game masters alike. Anybody
 * else gets a 404. Enforced in the service layer.
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalStatusController {

    private final JournalStatusService journalStatusService;

    /**
     * Retrieves whether the journal has changed or has news for the current user.
     *
     * @param campaignId The campaign ID
     * @param authentication The authenticated user
     * @return The state of the journal
     */
    @GetMapping("/status")
    public ResponseEntity<JournalStatusResponse> getStatus(
            @PathVariable Long campaignId,
            Authentication authentication) {

        return ResponseEntity.ok(journalStatusService.getStatus(campaignId, authentication));
    }

    /**
     * Remembers that the current user has opened a page, so that it is no longer new.
     *
     * @param campaignId The campaign ID
     * @param pageId The page ID
     * @param authentication The authenticated user
     * @return No content
     */
    @PutMapping("/pages/{pageId}/seen")
    public ResponseEntity<Void> markSeen(
            @PathVariable Long campaignId,
            @PathVariable String pageId,
            Authentication authentication) {

        journalStatusService.markSeen(campaignId, pageId, authentication);
        return ResponseEntity.noContent().build();
    }
}
