package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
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
import java.util.Set;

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
        store(read(request, null, JournalAudience.of(JournalAudienceKind.GM, Set.of()), journal), pin);
        pinRepository.save(pin);
        log(AuditAction.CAMPAIGN_JOURNAL_PIN_CREATED, campaignId, pin.getId(), auth);
        return read(pin, viewer);
    }

    /**
     * Replaces everything about a pin but who it is for. If two do so, the last one wins, unless its author
     * saw other readers than the pin has.
     *
     * @param campaignId the ID of the campaign
     * @param pinId the ID of the pin
     * @param request the pin as it is to be
     * @param auth the current user
     * @return the pin as stored
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such pin
     * @throws InvalidFieldException if the pin leads to a page the campaign doesn't have
     * @throws ReadersChangedException if this would change something, and the pin has other readers than the
     *                                 request says
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalPageResponse.Pin updatePin(Long campaignId, String pinId, JournalPinRequest request,
                                               Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        JournalPin pin = pinRepository.findOfCampaign(campaignId, pinId).orElseThrow(JournalAccess::notFound);
        VisibleJournal journal = journalVisibility.of(viewer);
        VisiblePage map = mapOf(pin, journal);
        VisiblePin before = find(pin, map);
        VisiblePin wanted = read(request, pinId, before.audience(), journal);
        if (!wanted.equals(before)) {
            JournalAudienceService.checkReaders(JournalRevision.ofReaders(map, before.audience()), request.readers());
        }
        store(wanted, pin);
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

    /** Reads the pin that a request asks for. */
    private VisiblePin read(JournalPinRequest request, String id, JournalAudience audience, VisibleJournal journal) {
        if (request.linkPageId() != null && journal.page(request.linkPageId()).isEmpty()) {
            throw new InvalidFieldException("linkPageId", "must be the ID of a page in this campaign");
        }
        String label = request.label() == null ? "" : PlainTextUtil.tidy(request.label()).strip();
        return new VisiblePin(id, request.x(), request.y(), label.isEmpty() ? null : label,
                request.sign() == null ? JournalPinSign.STAR : request.sign(), request.linkPageId(), audience);
    }

    /** Stores everything but the audience, which {@link JournalAudienceService} does. */
    private void store(VisiblePin wanted, JournalPin pin) {
        pin.setX(wanted.x());
        pin.setY(wanted.y());
        pin.setLabel(wanted.label());
        pin.setSign(wanted.sign());
        pin.setLinkPage(wanted.linkPageId() == null ? null : pageRepository.getReferenceById(wanted.linkPageId()));
    }

    private GmJournalPageResponse.Pin read(JournalPin pin, JournalViewer viewer) {
        VisibleJournal journal = journalVisibility.of(viewer);
        VisiblePage map = mapOf(pin, journal);
        return mapper.toPin(find(pin, map), map, journal);
    }

    private VisiblePage mapOf(JournalPin pin, VisibleJournal journal) {
        return journal.page(pin.getPage().getId()).orElseThrow();
    }

    private VisiblePin find(JournalPin pin, VisiblePage map) {
        return map.pins().stream()
                .filter(visible -> visible.id().equals(pin.getId()))
                .findFirst()
                .orElseThrow();
    }

    private void log(AuditAction action, Long campaignId, String pinId, Authentication auth) {
        auditLogger.log(action, AuditContext.forUser(auth).withCampaignId(campaignId).build(),
                "journal_pin_id: " + pinId);
    }
}
