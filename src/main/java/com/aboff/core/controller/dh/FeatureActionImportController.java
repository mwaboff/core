package com.aboff.core.controller.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.FeatureActionImportRequest;
import com.aboff.core.model.dto.dh.response.FeatureActionImportResponse;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.dh.FeatureActionImportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Imports the actions of existing domain cards. ADMIN/OWNER only.
 */
@RestController
@RequestMapping("/api/dh/feature-actions")
@RequiredArgsConstructor
public class FeatureActionImportController {

    private final FeatureActionImportService featureActionImportService;
    private final AuditLogger auditLogger;

    /**
     * Imports one batch, replacing the actions of every feature it lists.
     * <p>
     * {@code dryRun} has no default, so that nobody overwrites admin edits by forgetting a flag.
     * </p>
     *
     * <p>POST /api/dh/feature-actions/import?dryRun=true|false</p>
     *
     * @param dryRun      true to report what would happen without writing anything
     * @param request     the cards and their actions
     * @param httpRequest the HTTP servlet request, for IP extraction
     * @param auth        the authentication context, for audit logging
     * @return what was written, and every card that failed
     */
    @PostMapping("/import")
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public ResponseEntity<FeatureActionImportResponse> importActions(
            @RequestParam boolean dryRun,
            @Valid @RequestBody FeatureActionImportRequest request,
            HttpServletRequest httpRequest,
            Authentication auth) {

        long startTime = System.nanoTime();
        String path = "/api/dh/feature-actions/import?dryRun=" + dryRun;
        AuditContext ctx = AuditContext.forUser(auth).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "POST", path);

        FeatureActionImportResponse response = featureActionImportService.importActions(request, dryRun);

        auditLogger.requestCompleted(ctx, "POST", path, startTime);
        return ResponseEntity.ok(response);
    }
}
