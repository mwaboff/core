package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.EditConflictException;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalAudienceRequest;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.AuditLogger;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Changes who the pages of a campaign's journal, and the things on them, are for, and undoes such a
 * change. Every change stays on one page.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JournalAudienceService {

    private final CampaignRepository campaignRepository;
    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalAudienceWriter audienceWriter;
    private final JournalPageRepository pageRepository;
    private final JournalPartRepository partRepository;
    private final JournalPinRepository pinRepository;
    private final AuditLogger auditLogger;

    /**
     * Changes who a page, or something on a page, is for.
     *
     * @param campaignId the ID of the campaign
     * @param request what it is, who it is for, and whether its page opens with it
     * @param auth the current user
     * @return everything whose audience changed, for showing it and for undoing it
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such thing
     * @throws InvalidFieldException if the audience names somebody who isn't a player
     * @throws ReadersChangedException if the page has other readers than the request says
     * @throws IllegalStateException if the campaign has ended
     */
    public JournalAudienceChangeDto change(Long campaignId, UpdateJournalAudienceRequest request, Authentication auth) {
        JournalViewer gameMaster = journalAccess.gameMasterForChange(campaignId, auth);
        JournalItem item = new JournalItem(request.type(), request.id());
        return give(item, audienceWriter.read(campaignId, request.audience(), "audience"), request.opensPage(),
                request.readers(), gameMaster, auth);
    }

    /**
     * Changes who something is for, as a step of a larger change.
     *
     * @param item a page, or something on a page
     * @param audience who it is for from now on
     * @param opensPage whether its page opens with it
     * @param readers the readers of the page as the author saw them, or null to leave that unchecked
     * @param gameMaster the viewer that {@link JournalAccess#gameMasterForChange} made
     * @param auth the current user
     * @return everything whose audience changed
     * @throws EntityNotFoundException if the campaign has no such thing
     * @throws ReadersChangedException if this would change something, and the page has other readers
     */
    JournalAudienceChangeDto give(JournalItem item, JournalAudience audience, boolean opensPage, String readers,
                                  JournalViewer gameMaster, Authentication auth) {
        VisiblePage page = pageWith(Set.of(item), gameMaster).orElseThrow(JournalAccess::notFound);
        PageAudiences before = PageAudiences.of(page);
        PageAudiences given = before.with(Map.of(item, audience));
        PageAudiences after = opensPage ? given.openedBy(item) : given;
        if (!after.equals(before)) {
            checkReaders(JournalRevision.ofReaders(page), readers);
        }
        return store(before, after, gameMaster, auth);
    }

    /**
     * Makes sure that the author of a change saw who reads what they change.
     *
     * @param now the readers before the change, from {@link JournalRevision}
     * @param seen the readers as the author saw them, or null to leave that unchecked
     * @throws ReadersChangedException if they are others by now
     */
    static void checkReaders(String now, String seen) {
        if (seen != null && !seen.equals(now)) {
            throw new ReadersChangedException("Who can read this has changed in the meantime");
        }
    }

    /**
     * Undoes a change, all of it or nothing. If that lets a player see something again, nothing on the
     * page may have changed since, not even a text: they would get what was never meant for them.
     *
     * @param campaignId the ID of the campaign
     * @param change the change as it was answered
     * @param auth the current user
     * @return the change that undoing made
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws EditConflictException if something that matters has changed since
     * @throws InvalidFieldException if the two lists don't name the same things
     * @throws IllegalStateException if the campaign has ended
     */
    public JournalAudienceChangeDto undo(Long campaignId, JournalAudienceChangeDto change, Authentication auth) {
        JournalViewer gameMaster = journalAccess.gameMasterForChange(campaignId, auth);
        Map<JournalItem, JournalAudience> expected = audiences(change.now(), "now");
        Map<JournalItem, JournalAudience> wanted = audiences(change.before(), "before");
        if (!expected.keySet().equals(wanted.keySet())) {
            throw new InvalidFieldException("before", "must name the same things as now");
        }
        if (expected.isEmpty()) {
            return change;
        }

        VisiblePage page = pageWith(expected.keySet(), gameMaster).orElseThrow(this::changedSince);
        PageAudiences now = PageAudiences.of(page);
        PageAudiences restored = now.with(wanted);
        boolean isAsExpected = now.with(expected).equals(now)
                && areStillPlayers(wanted.values(), campaignId)
                && (!restored.showsMoreThan(now) || JournalRevision.of(page).equals(change.state()));
        if (!isAsExpected) {
            throw changedSince();
        }
        return store(now, restored, gameMaster, auth);
    }

    private JournalAudienceChangeDto store(PageAudiences before, PageAudiences after, JournalViewer gameMaster,
                                           Authentication auth) {
        after.audiences().forEach((item, audience) -> {
            if (!audience.equals(before.audienceOf(item))) {
                store(item, audience);
            }
        });
        JournalAudienceChangeDto change = before.changeTo(
                pageWith(Set.of(before.page()), gameMaster).orElseThrow());
        if (!change.now().isEmpty()) {
            auditLogger.log(AuditAction.CAMPAIGN_JOURNAL_AUDIENCE_UPDATED,
                    AuditContext.forUser(auth).withCampaignId(gameMaster.campaignId()).build(),
                    "%d on page_id: %s (campaign_id: %d)".formatted(
                            change.now().size(), before.page().id(), gameMaster.campaignId()));
        }
        return change;
    }

    private void store(JournalItem item, JournalAudience audience) {
        switch (item.type()) {
            case PAGE -> audienceWriter.set(pageRepository.getReferenceById(item.id()), audience);
            case PART -> audienceWriter.set(partRepository.getReferenceById(item.id()), audience);
            case PIN -> audienceWriter.set(pinRepository.getReferenceById(item.id()), audience);
        }
    }

    /** Finds the page that has all of these on it, or is one of them. */
    private Optional<VisiblePage> pageWith(Set<JournalItem> items, JournalViewer gameMaster) {
        return journalVisibility.of(gameMaster).pages().stream()
                .filter(page -> PageAudiences.of(page).audiences().keySet().containsAll(items))
                .findFirst();
    }

    private Map<JournalItem, JournalAudience> audiences(List<JournalAudienceChangeDto.Item> sent, String field) {
        Map<JournalItem, JournalAudience> audiences = new HashMap<>();
        for (JournalAudienceChangeDto.Item item : sent) {
            JournalAudienceDto audience = item.audience();
            Set<Long> userIds = audience.userIds() == null ? Set.of() : Set.copyOf(audience.userIds());
            JournalAudience previous = audiences.put(
                    new JournalItem(item.type(), item.id()), JournalAudience.of(audience.kind(), userIds));
            if (previous != null) {
                throw new InvalidFieldException(field, "must name each thing once");
            }
        }
        return audiences;
    }

    private boolean areStillPlayers(Collection<JournalAudience> audiences, Long campaignId) {
        Campaign campaign = campaignRepository.getReferenceById(campaignId);
        return audiences.stream().flatMap(audience -> audience.userIds().stream()).allMatch(campaign::isPlayer);
    }

    private EditConflictException changedSince() {
        return new EditConflictException("The journal was changed in the meantime");
    }
}
