package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalResponse;
import com.aboff.core.repository.dh.CampaignRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a campaign's journal as one of its players sees it, for that player or for a game master who
 * wants to see the same. The isolation matters, see {@link JournalVisibility}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class JournalReadingService {

    private final CampaignRepository campaignRepository;
    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalNews journalNews;
    private final PlayerJournalMapper mapper;

    /**
     * Reads the start of the journal: its pages, without their text, the player characters, and what
     * is new.
     *
     * @param campaignId the ID of the campaign
     * @param asUserId the ID of the player a game master wants to read as, null for a player
     * @param auth the current user
     * @return the journal of that player
     * @throws EntityNotFoundException if the user has no access
     * @throws InvalidFieldException if a game master names nobody, or somebody who isn't a player
     */
    public PlayerJournalResponse getJournal(Long campaignId, Long asUserId, Authentication auth) {
        JournalViewer viewer = journalAccess.reader(campaignId, asUserId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        String campaignName = campaignRepository.getReferenceById(campaignId).getName();
        return mapper.toJournal(campaignName, journal, journalNews.of(viewer, journal));
    }

    /**
     * Reads one page.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param asUserId the ID of the player a game master wants to read as, null for a player
     * @param auth the current user
     * @return the page as that player sees it
     * @throws EntityNotFoundException if the user has no access, or that player may not see the page
     * @throws InvalidFieldException if a game master names nobody, or somebody who isn't a player
     */
    public PlayerJournalPageResponse getPage(Long campaignId, String pageId, Long asUserId, Authentication auth) {
        JournalViewer viewer = journalAccess.reader(campaignId, asUserId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        VisiblePage page = journal.page(pageId).orElseThrow(JournalAccess::notFound);
        return mapper.toPage(page, journal);
    }
}
