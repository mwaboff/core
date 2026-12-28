package com.aboff.core.controller.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPageRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.dh.journal.JournalPageService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for the pages of a campaign's journal, for those who run the campaign.
 * <p>
 * For everyone else each address is a 404, whether or not the thing exists. Enforced in the service
 * layer. Players read through {@link JournalController}.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal/gm")
@RequiredArgsConstructor
public class JournalPageController {

    private final JournalPageService journalPageService;
    private final AuditLogger auditLogger;

    /**
     * Retrieves the start of the journal.
     *
     * @param campaignId The campaign ID
     * @param authentication The authenticated user
     * @return All pages, characters, NPCs and players
     */
    @GetMapping
    public ResponseEntity<GmJournalResponse> getJournal(
            @PathVariable Long campaignId,
            Authentication authentication) {

        return ResponseEntity.ok(journalPageService.getJournal(campaignId, authentication));
    }

    /**
     * Retrieves one page with everything on it.
     *
     * @param campaignId The campaign ID
     * @param pageId The page ID
     * @param authentication The authenticated user
     * @return The page
     */
    @GetMapping("/pages/{pageId}")
    public ResponseEntity<GmJournalPageResponse> getPage(
            @PathVariable Long campaignId,
            @PathVariable String pageId,
            Authentication authentication) {

        return ResponseEntity.ok(journalPageService.getPage(campaignId, pageId, authentication));
    }

    /**
     * Creates a page that only game masters see.
     *
     * @param campaignId The campaign ID
     * @param request The page
     * @param authentication The authenticated user
     * @param httpRequest The servlet request, for audit context
     * @return The created page
     */
    @PostMapping("/pages")
    public ResponseEntity<GmJournalPageResponse> createPage(
            @PathVariable Long campaignId,
            @Valid @RequestBody CreateJournalPageRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(authentication).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "POST", httpRequest.getRequestURI());

        GmJournalPageResponse response = journalPageService.createPage(campaignId, request, authentication);

        auditLogger.requestCompleted(ctx, "POST", httpRequest.getRequestURI(), startTime);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Replaces the contents of a page.
     *
     * @param campaignId The campaign ID
     * @param pageId The page ID
     * @param request The new contents
     * @param authentication The authenticated user
     * @param httpRequest The servlet request, for audit context
     * @return The page as stored
     */
    @PutMapping("/pages/{pageId}")
    public ResponseEntity<GmJournalPageResponse> updatePage(
            @PathVariable Long campaignId,
            @PathVariable String pageId,
            @Valid @RequestBody UpdateJournalPageRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(authentication).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "PUT", httpRequest.getRequestURI());

        GmJournalPageResponse response = journalPageService.updatePage(campaignId, pageId, request, authentication);

        auditLogger.requestCompleted(ctx, "PUT", httpRequest.getRequestURI(), startTime);
        return ResponseEntity.ok(response);
    }

    /**
     * Deletes a page for good.
     *
     * @param campaignId The campaign ID
     * @param pageId The page ID
     * @param authentication The authenticated user
     * @param httpRequest The servlet request, for audit context
     * @return An empty 204 response
     */
    @DeleteMapping("/pages/{pageId}")
    public ResponseEntity<Void> deletePage(
            @PathVariable Long campaignId,
            @PathVariable String pageId,
            Authentication authentication,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(authentication).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "DELETE", httpRequest.getRequestURI());

        journalPageService.deletePage(campaignId, pageId, authentication);

        auditLogger.requestCompleted(ctx, "DELETE", httpRequest.getRequestURI(), startTime);
        return ResponseEntity.noContent().build();
    }
}
