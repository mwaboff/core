package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.response.journal.PlayerJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalResponse;
import com.aboff.core.service.dh.journal.JournalReadingService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for reading a campaign's journal as a player.
 * <p>
 * Every answer holds only what that player may see. A game master names the player with {@code as}
 * and gets exactly the same answer. Anything somebody may not see is a 404. Enforced in the service
 * layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalController {

    private final JournalReadingService journalReadingService;

    /**
     * Retrieves the start of the journal.
     *
     * @param campaignId The campaign ID
     * @param asUserId The player to read as, for game masters only
     * @param authentication The authenticated user
     * @return The pages and player characters of the journal
     */
    @GetMapping
    public ResponseEntity<PlayerJournalResponse> getJournal(
            @PathVariable Long campaignId,
            @RequestParam(name = "as", required = false) Long asUserId,
            Authentication authentication) {

        return ResponseEntity.ok(journalReadingService.getJournal(campaignId, asUserId, authentication));
    }

    /**
     * Retrieves one page of the journal.
     *
     * @param campaignId The campaign ID
     * @param pageId The page ID
     * @param asUserId The player to read as, for game masters only
     * @param authentication The authenticated user
     * @return The page
     */
    @GetMapping("/pages/{pageId}")
    public ResponseEntity<PlayerJournalPageResponse> getPage(
            @PathVariable Long campaignId,
            @PathVariable String pageId,
            @RequestParam(name = "as", required = false) Long asUserId,
            Authentication authentication) {

        return ResponseEntity.ok(journalReadingService.getPage(campaignId, pageId, asUserId, authentication));
    }
}
