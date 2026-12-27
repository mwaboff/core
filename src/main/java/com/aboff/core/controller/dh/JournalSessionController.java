package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.request.journal.CreateJournalLineRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalSessionRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalLineRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalNewLineResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.service.dh.journal.JournalSessionService;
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
 * REST controller for running a session and writing its lines.
 * <p>
 * Only for the campaign's creator and game masters; everybody else gets a 404. Enforced in the
 * service layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal/gm")
@RequiredArgsConstructor
public class JournalSessionController {

    private final JournalSessionService journalSessionService;

    /**
     * Starts a session. The one that ran before ends.
     *
     * @param campaignId The campaign ID
     * @param request Its number and day, both optional
     * @param authentication The authenticated user
     * @return The page of the session
     */
    @PostMapping("/sessions")
    public ResponseEntity<GmJournalPageResponse> startSession(
            @PathVariable Long campaignId,
            @Valid @RequestBody JournalSessionRequest request,
            Authentication authentication) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(journalSessionService.startSession(campaignId, request, authentication));
    }

    /**
     * Ends the running session, if there is one.
     *
     * @param campaignId The campaign ID
     * @param authentication The authenticated user
     * @return An empty 204 response
     */
    @DeleteMapping("/sessions/running")
    public ResponseEntity<Void> endSession(
            @PathVariable Long campaignId,
            Authentication authentication) {

        journalSessionService.endSession(campaignId, authentication);
        return ResponseEntity.noContent().build();
    }

    /**
     * Writes a line of the running session.
     *
     * @param campaignId The campaign ID
     * @param request The line
     * @param authentication The authenticated user
     * @return The line, and who sees something now that they didn't see before
     */
    @PostMapping("/lines")
    public ResponseEntity<GmJournalNewLineResponse> addLine(
            @PathVariable Long campaignId,
            @Valid @RequestBody CreateJournalLineRequest request,
            Authentication authentication) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(journalSessionService.addLine(campaignId, request, authentication));
    }

    /**
     * Changes the text of a line.
     *
     * @param campaignId The campaign ID
     * @param lineId The line ID
     * @param request The new text
     * @param authentication The authenticated user
     * @return The line as stored
     */
    @PutMapping("/lines/{lineId}")
    public ResponseEntity<GmJournalPageResponse.Line> updateLine(
            @PathVariable Long campaignId,
            @PathVariable String lineId,
            @Valid @RequestBody UpdateJournalLineRequest request,
            Authentication authentication) {

        return ResponseEntity.ok(journalSessionService.updateLine(campaignId, lineId, request, authentication));
    }

    /**
     * Deletes a line for good.
     *
     * @param campaignId The campaign ID
     * @param lineId The line ID
     * @param authentication The authenticated user
     * @return An empty 204 response
     */
    @DeleteMapping("/lines/{lineId}")
    public ResponseEntity<Void> deleteLine(
            @PathVariable Long campaignId,
            @PathVariable String lineId,
            Authentication authentication) {

        journalSessionService.deleteLine(campaignId, lineId, authentication);
        return ResponseEntity.noContent().build();
    }
}
