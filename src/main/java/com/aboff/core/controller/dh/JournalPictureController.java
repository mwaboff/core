package com.aboff.core.controller.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPictureRequest;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.dh.journal.JournalPictureService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST controller for the pictures of a campaign's journal.
 * <p>
 * Players and game masters read them at the same address. A picture somebody may not see is a 404, like
 * one that doesn't exist. Enforced in the service layer.
 * </p>
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalPictureController {

    private final JournalPictureService journalPictureService;
    private final AuditLogger auditLogger;

    /**
     * Retrieves a picture. Browsers may keep it, but have to ask each time whether they may still show it.
     *
     * @param campaignId The campaign ID
     * @param pictureId The picture ID
     * @param size {@code small} for the small file; anything else gives the large one
     * @param authentication The authenticated user
     * @return The JPEG, or an empty 304 response if the browser has it
     */
    @GetMapping("/pictures/{pictureId}")
    public ResponseEntity<Resource> getPicture(
            @PathVariable Long campaignId,
            @PathVariable String pictureId,
            @RequestParam(required = false) String size,
            Authentication authentication) {

        boolean isSmall = "small".equals(size);
        Resource file = journalPictureService.getFile(campaignId, pictureId, isSmall, authentication);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CacheControl.noCache().cachePrivate())
                .eTag(isSmall ? pictureId + "-small" : pictureId)
                .body(file);
    }

    /**
     * Adds a picture.
     *
     * @param campaignId The campaign ID
     * @param large The picture as a JPEG
     * @param small The same picture as a small JPEG
     * @param title What it shows
     * @param authentication The authenticated user
     * @param httpRequest The servlet request, for audit context
     * @return The picture
     */
    @PostMapping("/gm/pictures")
    public ResponseEntity<JournalPictureResponse> addPicture(
            @PathVariable Long campaignId,
            @RequestParam MultipartFile large,
            @RequestParam MultipartFile small,
            @RequestParam(required = false) String title,
            Authentication authentication,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(authentication).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "POST", httpRequest.getRequestURI());

        JournalPictureResponse response =
                journalPictureService.addPicture(campaignId, large, small, title, authentication);

        auditLogger.requestCompleted(ctx, "POST", httpRequest.getRequestURI(), startTime);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * Changes the title of a picture.
     *
     * @param campaignId The campaign ID
     * @param pictureId The picture ID
     * @param request The title
     * @param authentication The authenticated user
     * @param httpRequest The servlet request, for audit context
     * @return The picture
     */
    @PutMapping("/gm/pictures/{pictureId}")
    public ResponseEntity<JournalPictureResponse> updatePicture(
            @PathVariable Long campaignId,
            @PathVariable String pictureId,
            @Valid @RequestBody UpdateJournalPictureRequest request,
            Authentication authentication,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(authentication).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "PUT", httpRequest.getRequestURI());

        JournalPictureResponse response =
                journalPictureService.updatePicture(campaignId, pictureId, request, authentication);

        auditLogger.requestCompleted(ctx, "PUT", httpRequest.getRequestURI(), startTime);
        return ResponseEntity.ok(response);
    }
}
