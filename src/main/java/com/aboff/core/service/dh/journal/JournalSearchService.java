package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.dto.dh.response.journal.GmJournalHitResponse;
import com.aboff.core.model.dto.dh.response.journal.PlayerJournalHitResponse;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Searches a campaign's journal, for a player or for a game master. How the words are found is in
 * {@link JournalSearch}. The isolation matters, see {@link JournalVisibility}.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class JournalSearchService {

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final PlayerJournalMapper playerMapper;

    /**
     * Searches what a player sees.
     *
     * @param campaignId the ID of the campaign
     * @param query the words
     * @param asUserId the ID of the player a game master wants to read as, null for a player
     * @param auth the current user
     * @return the best hits
     * @throws EntityNotFoundException if the user has no access
     * @throws InvalidFieldException if the query is too short or too long, or a game master names
     *                               nobody, or somebody who isn't a player
     */
    public List<PlayerJournalHitResponse> searchAsPlayer(Long campaignId, String query, Long asUserId,
                                                         Authentication auth) {
        VisibleJournal journal = journalVisibility.of(journalAccess.reader(campaignId, asUserId, auth));
        return JournalSearch.find(journal, query).stream().map(playerMapper::toHit).toList();
    }

    /**
     * Searches everything.
     *
     * @param campaignId the ID of the campaign
     * @param query the words
     * @param auth the current user
     * @return the best hits
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws InvalidFieldException if the query is too short or too long
     */
    public List<GmJournalHitResponse> searchAsGameMaster(Long campaignId, String query, Authentication auth) {
        VisibleJournal journal = journalVisibility.of(journalAccess.gameMaster(campaignId, auth));
        return JournalSearch.find(journal, query).stream().map(this::toGameMastersHit).toList();
    }

    private GmJournalHitResponse toGameMastersHit(JournalSearch.Hit hit) {
        JournalAudience audience = hit.part() != null ? hit.part().audience() : hit.page().audience();
        return new GmJournalHitResponse(
                hit.page().id(),
                hit.part() != null ? hit.part().id() : null,
                hit.page().kind(),
                hit.page().title(),
                hit.snippet(),
                new JournalAudienceDto(
                        audience.kind(),
                        audience.isForSome() ? audience.userIds().stream().sorted().toList() : null));
    }
}
