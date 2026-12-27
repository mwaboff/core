package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalAudienceRequest;
import com.aboff.core.service.dh.journal.JournalAudienceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for changing who the things in a campaign's journal are for.
 * <p>
 * Only for the campaign's creator and game masters; everybody else gets a 404. Enforced in the
 * service layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal/gm/audience")
@RequiredArgsConstructor
public class JournalAudienceController {

    private final JournalAudienceService journalAudienceService;

    /**
     * Changes who a page, or something on a page, is for.
     *
     * @param campaignId The campaign ID
     * @param request What it is and who it is for
     * @param authentication The authenticated user
     * @return Everything whose audience changed
     */
    @PutMapping
    public ResponseEntity<JournalAudienceChangeDto> changeAudience(
            @PathVariable Long campaignId,
            @Valid @RequestBody UpdateJournalAudienceRequest request,
            Authentication authentication) {

        return ResponseEntity.ok(journalAudienceService.change(campaignId, request, authentication));
    }

    /**
     * Undoes such a change.
     *
     * @param campaignId The campaign ID
     * @param change The change as it was answered
     * @param authentication The authenticated user
     * @return The change that undoing made
     */
    @PutMapping("/undo")
    public ResponseEntity<JournalAudienceChangeDto> undoChange(
            @PathVariable Long campaignId,
            @Valid @RequestBody JournalAudienceChangeDto change,
            Authentication authentication) {

        return ResponseEntity.ok(journalAudienceService.undo(campaignId, change, authentication));
    }
}
