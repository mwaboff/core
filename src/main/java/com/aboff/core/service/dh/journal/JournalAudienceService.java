package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.EditConflictException;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalAudienceRequest;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.repository.dh.CampaignRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static java.util.stream.Collectors.toSet;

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
    private final JournalAudit journalAudit;

    /**
     * Changes who a page, or something on a page, is for.
     *
     * @param campaignId the ID of the campaign
     * @param request what it is, who it is for, and whether its page opens with it
     * @param auth the current user
     * @return everything whose audience changed, for showing it and for undoing it
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such thing
     * @throws InvalidFieldException if the audience names somebody who isn't a player
     * @throws EditConflictException if what it gives to somebody isn't as the request says any more
     * @throws ReadersChangedException if the page has other readers than the request says
     * @throws IllegalStateException if the campaign has ended
     */
    public JournalAudienceChangeDto change(Long campaignId, UpdateJournalAudienceRequest request, Authentication auth) {
        JournalViewer gameMaster = journalAccess.gameMasterForChange(campaignId, auth);
        JournalItem item = new JournalItem(request.type(), request.id());
        return give(item, audienceWriter.read(campaignId, request.audience(), "audience"), request.opensPage(),
                request.readers(), request.seen(), gameMaster, auth);
    }

    /**
     * Changes who something is for, as a step of a larger change.
     * <p>
     * Whatever gives players something that is stored already has to go through here, with the stamps from
     * its request: only here is it made sure that nobody gets anything but what its author saw.
     * {@link #undo} does that with the state of the whole page, and saving a page has the texts and who they are
     * for in one request.
     * </p>
     *
     * @param item a page, or something on a page
     * @param audience who it is for from now on
     * @param opensPage whether its page opens with it
     * @param readers the readers of the page as the author saw them, or null to leave that unchecked. Not needed
     *                with {@code seen}, which covers them
     * @param seen the stamps of the page and the things on it as the author saw them, by their IDs. The page may be
     *             missing if nobody newly gets it, and for a line. Null to leave all that unchecked; then the
     *             answer has no stamps
     * @param gameMaster the viewer that {@link JournalAccess#gameMasterForChange} made
     * @param auth the current user
     * @return everything whose audience changed
     * @throws EntityNotFoundException if the campaign has no such thing
     * @throws EditConflictException if somebody would get something that isn't as the author saw it
     * @throws ReadersChangedException if this would change something, and the page has other readers
     */
    JournalAudienceChangeDto give(JournalItem item, JournalAudience audience, boolean opensPage, String readers,
                                  Map<String, String> seen, JournalViewer gameMaster, Authentication auth) {
        VisiblePage page = pageWith(Set.of(item), gameMaster).orElseThrow(JournalAccess::notFound);
        PageAudiences before = PageAudiences.of(page);
        PageAudiences given = before.with(Map.of(item, audience));
        PageAudiences after = opensPage ? given.openedBy(item) : given;
        if (!after.equals(before)) {
            checkReaders(JournalRevision.ofReaders(page), readers);
        }
        if (seen == null) {
            return store(before, after, Set.of(), gameMaster, auth);
        }
        Set<String> asSeen = asIn(seen, page);
        Set<String> newlyShown = after.shownMoreThanIn(before).stream().map(JournalItem::id).collect(toSet());
        if (!newlyShown.isEmpty() && !asSeen.containsAll(toCompare(newlyShown, item, page, seen))) {
            throw changedSince();
        }
        return store(before, after, asSeen, gameMaster, auth);
    }

    /** Whatever somebody newly gets, and the page: who has it decides who gets the things on it. */
    private static Set<String> toCompare(Set<String> newlyShown, JournalItem item, VisiblePage page, Map<String, String> seen) {
        Set<String> ids = new HashSet<>(newlyShown);
        ids.add(page.id());
        boolean isLine = page.lines().stream().anyMatch(line -> line.part().id().equals(item.id()));
        boolean mayLackPage = isLine || !newlyShown.contains(page.id());
        if (mayLackPage && !seen.containsKey(page.id())) {
            ids.remove(page.id());
        }
        return ids;
    }

    /** The IDs of the page and the things on it that have the same stamps as in a request. */
    private static Set<String> asIn(Map<String, String> stamps, VisiblePage page) {
        return JournalRevision.stampsOn(page).entrySet().stream()
                .filter(stamp -> stamp.getValue().equals(stamps.get(stamp.getKey())))
                .map(Map.Entry::getKey)
                .collect(toSet());
    }

    /**
     * Makes sure that the author of a change saw who reads what they change. This is for saving a text: who
     * would read it. For giving one, {@link #give} compares stamps: what would be read.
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
        Map<String, String> stamps = new HashMap<>();
        change.now().forEach(item -> stamps.put(item.id(), item.stamp()));
        return store(now, restored, asIn(stamps, page), gameMaster, auth);
    }

    private JournalAudienceChangeDto store(PageAudiences before, PageAudiences after, Set<String> asSeen,
                                           JournalViewer gameMaster, Authentication auth) {
        after.audiences().forEach((item, audience) -> {
            if (!audience.equals(before.audienceOf(item))) {
                store(item, audience);
            }
        });
        JournalAudienceChangeDto change = before.changeTo(
                pageWith(Set.of(before.page()), gameMaster).orElseThrow(), asSeen);
        if (!change.now().isEmpty()) {
            journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_AUDIENCE_UPDATED, gameMaster.campaignId(),
                    "%d on journal_page_id: %s".formatted(change.now().size(), before.page().id()), auth);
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
