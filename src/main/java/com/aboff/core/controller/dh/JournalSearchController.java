package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.response.journal.GmJournalHitResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalHitResponse;
import com.aboff.core.service.dh.journal.JournalSearchService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST controller for searching a campaign's journal. A search finds only what the reader may see.
 * Enforced in the service layer.
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalSearchController {

    private final JournalSearchService journalSearchService;

    /**
     * Searches the journal as a player.
     *
     * @param campaignId The campaign ID
     * @param query The words, 2 to 100 characters
     * @param asUserId The player to read as, for game masters only
     * @param authentication The authenticated user
     * @return The best hits
     */
    @GetMapping("/search")
    public ResponseEntity<List<PlayerJournalHitResponse>> searchAsPlayer(
            @PathVariable Long campaignId,
            @RequestParam(name = "q") String query,
            @RequestParam(name = "as", required = false) Long asUserId,
            Authentication authentication) {

        return ResponseEntity.ok(
                journalSearchService.searchAsPlayer(campaignId, query, asUserId, authentication));
    }

    /**
     * Searches the whole journal, for its game masters.
     *
     * @param campaignId The campaign ID
     * @param query The words, 2 to 100 characters
     * @param authentication The authenticated user
     * @return The best hits
     */
    @GetMapping("/gm/search")
    public ResponseEntity<List<GmJournalHitResponse>> searchAsGameMaster(
            @PathVariable Long campaignId,
            @RequestParam(name = "q") String query,
            Authentication authentication) {

        return ResponseEntity.ok(journalSearchService.searchAsGameMaster(campaignId, query, authentication));
    }
}
