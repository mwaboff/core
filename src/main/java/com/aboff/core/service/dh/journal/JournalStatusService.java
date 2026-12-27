package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalStatusResponse;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.JournalRole;
import com.aboff.core.repository.dh.CampaignRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Tells whether somebody's journal has changed or has news, and remembers what they opened.
 */
@Service
@RequiredArgsConstructor
public class JournalStatusService {

    /** Stands for whatever is being typed. No stored text can be the same: it has no control characters. */
    private static final String BEING_TYPED = "\0";

    private final CampaignRepository campaignRepository;
    private final JournalStateRepository stateRepository;
    private final JournalSeenRepository seenRepository;
    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalPlayers journalPlayers;
    private final JournalNews journalNews;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    /**
     * Makes sure that the current user may read the journal, without reading it.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @throws EntityNotFoundException if the user has no access
     */
    @Transactional(readOnly = true)
    public void checkAccess(Long campaignId, Authentication auth) {
        journalAccess.member(campaignId, auth);
    }

    /**
     * Reads the state of the journal for the current user. The isolation matters, see
     * {@link JournalVisibility}.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return their role, revision, whether they have news, and what is on the table
     * @throws EntityNotFoundException if the user has no access
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JournalStatusResponse getStatus(Long campaignId, Authentication auth) {
        JournalViewer viewer = journalAccess.member(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        return new JournalStatusResponse(
                viewer.isGameMaster() ? JournalRole.GM : JournalRole.PLAYER,
                revisionOf(viewer, journal),
                !journalNews.of(viewer, journal).isEmpty(),
                journal.toTableNote());
    }

    /**
     * Reads what a live connection has to know about the current user's journal. The isolation matters,
     * see {@link JournalVisibility}.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return who they are in the journal, and its revisions
     * @throws EntityNotFoundException if the user has no access
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    JournalStreamState getStreamState(Long campaignId, Authentication auth) {
        JournalViewer viewer = journalAccess.member(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        VisibleJournal withoutTyping = stateRepository.findById(campaignId)
                .map(JournalState::getLiveLine)
                .map(line -> journal.withLineText(line.getId(), BEING_TYPED))
                .orElse(journal);
        return new JournalStreamState(!viewer.isGameMaster(), revisionOf(viewer, journal),
                revisionOf(viewer, withoutTyping));
    }

    /**
     * Remembers that a player has opened a page. For a game master nothing happens. This belongs to
     * reading, so it works in an ended campaign too.
     * <p>
     * Reading and storing are two transactions, so that nobody waits for the reading. If the player
     * loses the page in between, a mark is left that shows them nothing.
     * </p>
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param auth the current user
     * @throws EntityNotFoundException if the user has no access, or is a player who may not see the page
     */
    public void markSeen(Long campaignId, String pageId, Authentication auth) {
        TransactionTemplate reading = new TransactionTemplate(transactionManager);
        reading.setReadOnly(true);
        reading.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        JournalViewer viewer = reading.execute(_ -> whoOpens(campaignId, pageId, auth));
        if (viewer.isGameMaster()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (seenRepository.update(viewer.userId(), pageId, now) == 0) {
            seenRepository.insert(viewer.userId(), pageId, now);
        }
    }

    private String revisionOf(JournalViewer viewer, VisibleJournal journal) {
        Campaign campaign = campaignRepository.getReferenceById(viewer.campaignId());
        return viewer.isGameMaster()
                ? JournalRevision.forGameMaster(campaign, journal, journalPlayers.of(viewer.campaignId()))
                : JournalRevision.of(campaign.getName(), journal);
    }

    private JournalViewer whoOpens(Long campaignId, String pageId, Authentication auth) {
        JournalViewer viewer = journalAccess.member(campaignId, auth);
        if (!viewer.isGameMaster()) {
            journalVisibility.of(viewer).page(pageId).orElseThrow(JournalAccess::notFound);
        }
        return viewer;
    }
}
