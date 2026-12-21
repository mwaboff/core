package com.aboff.core.controller.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.FeatureActionShardImportRequest;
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
 * Admin-only import endpoint for the Feature Actions encoding pipeline
 * ({@code .research/feature-actions/}). Attaches one shard's encoded actions to EXISTING
 * {@code features} rows -- it never creates a card or a feature, only their action data.
 * <p>
 * ADMIN/OWNER only, matching the house pattern for bulk content endpoints (see
 * {@code DomainCardController#createDomainCardsBulk}, {@code AdminController#updateContentSrd}).
 * </p>
 */
@RestController
@RequestMapping("/api/dh/feature-actions")
@RequiredArgsConstructor
public class FeatureActionImportController {

    private final FeatureActionImportService featureActionImportService;
    private final AuditLogger auditLogger;

    /**
     * Imports one shard.
     * <p>
     * {@code dryRun} is a required parameter rather than a defaulted one, deliberately: a
     * write this destructive (it hard-deletes and replaces a feature's entire action set)
     * should never happen because a caller forgot a flag. Pass {@code dryRun=true} to compute
     * and review the full diff -- matches, writes, and every failure -- before passing
     * {@code dryRun=false} to commit it.
     * </p>
     *
     * <p>POST /api/dh/feature-actions/import?dryRun=true|false</p>
     *
     * @param dryRun      true to compute the diff only; false to write it
     * @param shard       the shard payload (one file from {@code .research/feature-actions/shards/})
     * @param httpRequest the HTTP servlet request, for IP extraction
     * @param auth        the authentication context, for audit logging
     * @return a full accounting of what matched, what was written, and every failure
     */
    @PostMapping("/import")
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public ResponseEntity<FeatureActionImportResponse> importShard(
            @RequestParam boolean dryRun,
            @Valid @RequestBody FeatureActionShardImportRequest shard,
            HttpServletRequest httpRequest,
            Authentication auth) {

        long startTime = System.nanoTime();
        AuditContext ctx = AuditContext.forUser(auth).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "POST", "/api/dh/feature-actions/import?dryRun=" + dryRun);

        FeatureActionImportResponse response = featureActionImportService.importShard(shard, dryRun);

        auditLogger.requestCompleted(ctx, "POST", "/api/dh/feature-actions/import?dryRun=" + dryRun, startTime);
        return ResponseEntity.ok(response);
    }
}
