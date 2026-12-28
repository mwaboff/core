package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.EditConflictException;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.request.journal.ShareJournalFearRequest;
import com.aboff.core.model.dto.dh.request.journal.ShowJournalPageRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalFearResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalShownResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTableResponse;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalShowing;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.repository.dh.CampaignRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Puts a page on the table, where all players look at the same thing, and shares the Fear with them.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JournalTableService {

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalAudienceService audienceService;
    private final JournalStateWriter stateWriter;
    private final JournalPageRepository pageRepository;
    private final JournalShowingRepository showingRepository;
    private final CampaignRepository campaignRepository;
    private final PlayerJournalMapper playerMapper;
    private final GmJournalMapper gameMasterMapper;
    private final JournalAudit journalAudit;
    private final Clock clock;

    /**
     * Reads the table.
     *
     * @param campaignId the ID of the campaign
     * @param asUserId the ID of the player a game master wants to read as, null for a player
     * @param auth the current user
     * @return what is on it, the last lines and the Fear
     * @throws EntityNotFoundException if the user has no access
     * @throws InvalidFieldException if a game master names nobody, or somebody who isn't a player
     */
    @ReadsJournal
    public JournalTableResponse getTable(Long campaignId, Long asUserId, Authentication auth) {
        VisibleJournal journal = journalVisibility.of(journalAccess.reader(campaignId, asUserId, auth));
        return playerMapper.toTable(journalVisibility.forTable(journal));
    }

    /**
     * Puts a page on the table in place of what was there. If it is there already, nothing happens.
     *
     * @param campaignId the ID of the campaign
     * @param request the page, and whether to give it to everyone for this
     * @param auth the current user
     * @return what is on the table, and who sees the page now that didn't see it before
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such page
     * @throws EditConflictException if the page isn't for everyone and the request doesn't share it, or if what it
     *                               gives to somebody isn't as the request says any more
     * @throws ReadersChangedException if this would share the page, and it has other readers than the request says
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalShownResponse show(Long campaignId, ShowJournalPageRequest request, Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        VisiblePage page = journalVisibility.of(viewer).page(request.pageId()).orElseThrow(JournalAccess::notFound);
        if (!page.audience().isForEveryone() && !request.sharesPage()) {
            throw new EditConflictException("Not everyone has this page");
        }
        JournalAudienceChangeDto change = audienceService.give(new JournalItem(JournalItemType.PAGE, page.id()),
                JournalAudience.EVERYONE, false, request.readers(), request.seen(), viewer, auth);

        JournalState state = stateWriter.of(campaignId);
        if (state.getShownPage() == null || !state.getShownPage().getId().equals(page.id())) {
            state.setShownPage(pageRepository.getReferenceById(page.id()));
            state.setShownAt(LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS));
            rememberShowing(state);
            journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_PAGE_SHOWN, campaignId, "journal_page_id: " + page.id(), auth);
        }
        return new GmJournalShownResponse(journalVisibility.of(viewer).toTableNote(), change);
    }

    /**
     * Leaves nothing on the table. Whoever got a page keeps it.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws IllegalStateException if the campaign has ended
     */
    public void clear(Long campaignId, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        clear(campaignId, stateWriter.of(campaignId), auth);
    }

    /**
     * Leaves nothing on the table, as a step of a larger change. If nothing is on it, nothing happens.
     *
     * @param campaignId the ID of the campaign
     * @param state the state of its journal
     * @param auth the current user
     */
    void clear(Long campaignId, JournalState state, Authentication auth) {
        if (state.getShownPage() != null) {
            stateWriter.clearTable(state);
            journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_TABLE_CLEARED, campaignId, "table empty", auth);
        }
    }

    /**
     * Shows the Fear to the players or hides it.
     *
     * @param campaignId the ID of the campaign
     * @param request whether they see it
     * @param auth the current user
     * @return the Fear
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalFearResponse shareFear(Long campaignId, ShareJournalFearRequest request, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        Campaign campaign = campaignRepository.getReferenceById(campaignId);
        campaign.setFearShared(request.shared());
        journalAudit.log(AuditAction.CAMPAIGN_FEAR_SHARED, campaignId, "shared: " + request.shared(), auth);
        return gameMasterMapper.toFear(new VisibleFear(campaign.getFear(), campaign.isFearShared()));
    }

    /**
     * Notes on the running session, if there is one, what is on the table. The session's own page is
     * left out.
     *
     * @param state the state of the journal
     */
    void rememberShowing(JournalState state) {
        JournalPage session = state.getRunningPage();
        JournalPage page = state.getShownPage();
        if (session == null || page == null || page.getId().equals(session.getId())) {
            return;
        }
        if (!showingRepository.existsById(new JournalShowing.Key(session.getId(), page.getId()))) {
            showingRepository.save(new JournalShowing(session, page, state.getShownAt()));
        }
    }
}
