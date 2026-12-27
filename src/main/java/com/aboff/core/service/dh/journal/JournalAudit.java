package com.aboff.core.service.dh.journal;

import com.aboff.core.model.AuditContext;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.service.AuditLogger;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Writes the journal's lines in the audit log.
 */
@Component
@RequiredArgsConstructor
class JournalAudit {

    private final AuditLogger auditLogger;

    /**
     * Logs a change.
     *
     * @param action what was done
     * @param campaignId the ID of the campaign
     * @param detail what it was done to, such as {@code journal_page_id: k3x9m2qp7d4w}. No texts: the log
     *               isn't for them
     * @param auth the current user
     */
    void log(AuditAction action, Long campaignId, String detail, Authentication auth) {
        auditLogger.log(action, AuditContext.forUser(auth).withCampaignId(campaignId).build(), detail);
    }
}
