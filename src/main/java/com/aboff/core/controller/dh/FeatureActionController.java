package com.aboff.core.controller.dh;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.UpdateFeatureActionsRequest;
import com.aboff.core.model.dto.dh.response.FeatureActionsResponse;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.dh.FeatureActionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reads and edits the actions of one feature. ADMIN/OWNER only.
 */
@RestController
@RequestMapping("/api/dh/features/{featureId}/actions")
@RequiredArgsConstructor
public class FeatureActionController {

    private final FeatureActionService featureActionService;
    private final AuditLogger auditLogger;

    /**
     * Retrieves a feature's actions, including the fields only admins see.
     *
     * <p>GET /api/dh/features/{featureId}/actions</p>
     *
     * @param featureId   the feature ID
     * @param auth        the authentication context, for audit logging
     * @param httpRequest the HTTP servlet request, for IP extraction
     * @return the feature's actions, in display order
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public ResponseEntity<FeatureActionsResponse> getActions(
            @PathVariable Long featureId,
            Authentication auth,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        String path = "/api/dh/features/" + featureId + "/actions";
        AuditContext ctx = AuditContext.forUser(auth).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "GET", path);

        FeatureActionsResponse response = featureActionService.getActions(featureId);

        auditLogger.requestCompleted(ctx, "GET", path, startTime);
        return ResponseEntity.ok(response);
    }

    /**
     * Replaces a feature's whole list of actions. An action sent with its ID keeps it, one sent
     * without an ID is added, and one that is left out is removed.
     *
     * <p>PUT /api/dh/features/{featureId}/actions</p>
     *
     * @param featureId   the feature ID
     * @param request     the feature's complete list of actions, in display order
     * @param auth        the authentication context, for audit logging
     * @param httpRequest the HTTP servlet request, for IP extraction
     * @return the actions as saved
     */
    @PutMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
    public ResponseEntity<FeatureActionsResponse> updateActions(
            @PathVariable Long featureId,
            @Valid @RequestBody UpdateFeatureActionsRequest request,
            Authentication auth,
            HttpServletRequest httpRequest) {

        long startTime = System.nanoTime();
        String path = "/api/dh/features/" + featureId + "/actions";
        AuditContext ctx = AuditContext.forUser(auth).withIp(httpRequest.getRemoteAddr()).build();
        auditLogger.requestReceived(ctx, "PUT", path);

        FeatureActionsResponse response = featureActionService.updateActions(featureId, request, auth);

        auditLogger.requestCompleted(ctx, "PUT", path, startTime);
        return ResponseEntity.ok(response);
    }
}
