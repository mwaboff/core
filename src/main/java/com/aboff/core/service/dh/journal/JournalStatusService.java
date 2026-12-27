package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalStatusResponse;
import com.aboff.core.model.entity.dh.JournalSeen;
import com.aboff.core.model.enums.JournalRole;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Tells whether somebody's journal has changed or has news, and remembers what they opened.
 */
@Service
@RequiredArgsConstructor
public class JournalStatusService {

    private final CampaignRepository campaignRepository;
    private final UserRepository userRepository;
    private final JournalPageRepository pageRepository;
    private final JournalSeenRepository seenRepository;
    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalNews journalNews;
    private final Clock clock;

    /**
     * Reads the state of the journal for the current user. The isolation matters, see
     * {@link JournalVisibility}.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return their role, revision and whether they have news
     * @throws EntityNotFoundException if the user has no access
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JournalStatusResponse getStatus(Long campaignId, Authentication auth) {
        JournalViewer viewer = journalAccess.member(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        String campaignName = campaignRepository.getReferenceById(campaignId).getName();
        return new JournalStatusResponse(
                viewer.isGameMaster() ? JournalRole.GM : JournalRole.PLAYER,
                JournalRevision.of(campaignName, journal),
                !journalNews.of(viewer, journal).isEmpty());
    }

    /**
     * Remembers that a player has opened a page. For a game master nothing happens. This belongs to
     * reading, so it works in an ended campaign too.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param auth the current user
     * @throws EntityNotFoundException if the user has no access, or is a player who may not see the page
     */
    @Transactional
    public void markSeen(Long campaignId, String pageId, Authentication auth) {
        JournalViewer viewer = journalAccess.memberWithLock(campaignId, auth);
        if (viewer.isGameMaster()) {
            return;
        }
        journalVisibility.of(viewer).page(pageId).orElseThrow(JournalAccess::notFound);
        seenRepository.save(new JournalSeen(
                userRepository.getReferenceById(viewer.userId()),
                pageRepository.getReferenceById(pageId),
                LocalDateTime.now(clock)));
    }
}
