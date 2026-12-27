package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.journal.JournalPinRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.util.PlainTextUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Sets, changes and removes the pins on a campaign's maps for those who run it.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JournalPinService {

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalPageRepository pageRepository;
    private final JournalPinRepository pinRepository;
    private final GmJournalMapper mapper;
    private final AuditLogger auditLogger;
    private final Clock clock;

    /**
     * Sets a pin that only game masters see.
     *
     * @param campaignId the ID of the campaign
     * @param mapId the ID of the page of the map
     * @param request the pin
     * @param auth the current user
     * @return the pin as stored
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such map
     * @throws InvalidFieldException if the pin leads to a page the campaign doesn't have, or the map is full
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalPageResponse.Pin addPin(Long campaignId, String mapId, JournalPinRequest request,
                                            Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        VisiblePage map = journal.page(mapId)
                .filter(page -> page.kind() == JournalPageKind.MAP)
                .orElseThrow(JournalAccess::notFound);
        if (map.pins().size() >= JournalLimits.PINS) {
            throw new InvalidFieldException("pins", "The map is full: %d pins".formatted(JournalLimits.PINS));
        }
        JournalPin pin = JournalPin.builder()
                .page(pageRepository.getReferenceById(mapId))
                .audience(JournalAudienceKind.GM)
                .audienceAt(LocalDateTime.now(clock))
                .build();
        store(request, pin, journal);
        pinRepository.save(pin);
        log(AuditAction.CAMPAIGN_JOURNAL_PIN_CREATED, campaignId, pin.getId(), auth);
        return read(pin, viewer);
    }

    /**
     * Replaces everything about a pin but who it is for. If two do so, the last one wins.
     *
     * @param campaignId the ID of the campaign
     * @param pinId the ID of the pin
     * @param request the pin as it is to be
     * @param auth the current user
     * @return the pin as stored
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such pin
     * @throws InvalidFieldException if the pin leads to a page the campaign doesn't have
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalPageResponse.Pin updatePin(Long campaignId, String pinId, JournalPinRequest request,
                                               Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        JournalPin pin = pinRepository.findOfCampaign(campaignId, pinId).orElseThrow(JournalAccess::notFound);
        store(request, pin, journalVisibility.of(viewer));
        log(AuditAction.CAMPAIGN_JOURNAL_PIN_UPDATED, campaignId, pinId, auth);
        return read(pin, viewer);
    }

    /**
     * Deletes a pin for good.
     *
     * @param campaignId the ID of the campaign
     * @param pinId the ID of the pin
     * @param auth the current user
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such pin
     * @throws IllegalStateException if the campaign has ended
     */
    public void deletePin(Long campaignId, String pinId, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        pinRepository.delete(pinRepository.findOfCampaign(campaignId, pinId).orElseThrow(JournalAccess::notFound));
        log(AuditAction.CAMPAIGN_JOURNAL_PIN_DELETED, campaignId, pinId, auth);
    }

    private void store(JournalPinRequest request, JournalPin pin, VisibleJournal journal) {
        if (request.linkPageId() != null && journal.page(request.linkPageId()).isEmpty()) {
            throw new InvalidFieldException("linkPageId", "must be the ID of a page in this campaign");
        }
        String label = request.label() == null ? "" : PlainTextUtil.tidy(request.label()).strip();
        pin.setX(request.x());
        pin.setY(request.y());
        pin.setLabel(label.isEmpty() ? null : label);
        pin.setSign(request.sign() == null ? JournalPinSign.STAR : request.sign());
        pin.setLinkPage(request.linkPageId() == null ? null : pageRepository.getReferenceById(request.linkPageId()));
    }

    private GmJournalPageResponse.Pin read(JournalPin pin, JournalViewer viewer) {
        VisibleJournal journal = journalVisibility.of(viewer);
        return journal.page(pin.getPage().getId()).orElseThrow().pins().stream()
                .filter(visible -> visible.id().equals(pin.getId()))
                .findFirst()
                .map(visible -> mapper.toPin(visible, journal))
                .orElseThrow();
    }

    private void log(AuditAction action, Long campaignId, String pinId, Authentication auth) {
        auditLogger.log(action, AuditContext.forUser(auth).withCampaignId(campaignId).build(),
                "journal_pin_id: " + pinId);
    }
}
