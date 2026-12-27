package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.journal.ShareJournalFearRequest;
import com.aboff.core.model.dto.dh.request.journal.ShowJournalPageRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalFearResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalShownResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTableResponse;
import com.aboff.core.service.dh.journal.JournalTableService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for the table of a campaign's journal, where all players see the same.
 * <p>
 * Players read it, and game masters name a player with {@code as}. The addresses below {@code /gm} are
 * a 404 for everybody but the campaign's creator and game masters. Enforced in the service layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalTableController {

    private final JournalTableService journalTableService;

    /**
     * Retrieves the table.
     *
     * @param campaignId The campaign ID
     * @param asUserId The player to read as, for game masters only
     * @param authentication The authenticated user
     * @return The page on it, the last lines of the running session and the Fear
     */
    @GetMapping("/table")
    public ResponseEntity<JournalTableResponse> getTable(
            @PathVariable Long campaignId,
            @RequestParam(name = "as", required = false) Long asUserId,
            Authentication authentication) {

        return ResponseEntity.ok(journalTableService.getTable(campaignId, asUserId, authentication));
    }

    /**
     * Puts a page on the table.
     *
     * @param campaignId The campaign ID
     * @param request The page, and whether to share it for this
     * @param authentication The authenticated user
     * @return What is on the table, and who sees the page now that didn't see it before
     */
    @PutMapping("/gm/table")
    public ResponseEntity<GmJournalShownResponse> show(
            @PathVariable Long campaignId,
            @Valid @RequestBody ShowJournalPageRequest request,
            Authentication authentication) {

        return ResponseEntity.ok(journalTableService.show(campaignId, request, authentication));
    }

    /**
     * Leaves nothing on the table.
     *
     * @param campaignId The campaign ID
     * @param authentication The authenticated user
     * @return An empty 204 response
     */
    @DeleteMapping("/gm/table")
    public ResponseEntity<Void> clear(
            @PathVariable Long campaignId,
            Authentication authentication) {

        journalTableService.clear(campaignId, authentication);
        return ResponseEntity.noContent().build();
    }

    /**
     * Shows the Fear to the players or hides it.
     *
     * @param campaignId The campaign ID
     * @param request Whether they see it
     * @param authentication The authenticated user
     * @return The Fear
     */
    @PutMapping("/gm/fear")
    public ResponseEntity<GmJournalFearResponse> shareFear(
            @PathVariable Long campaignId,
            @Valid @RequestBody ShareJournalFearRequest request,
            Authentication authentication) {

        return ResponseEntity.ok(journalTableService.shareFear(campaignId, request, authentication));
    }
}
