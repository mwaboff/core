package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalChanged;
import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.CampaignService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Decides who somebody is in a campaign's journal. What they see follows from that in
 * {@link JournalVisibility}.
 * <p>
 * The creator and the game masters run the campaign; everyone else in its list of players is a
 * player. The role a user has on the site doesn't count here, and nobody else has access. Every
 * refusal is the same "Not found", whatever its reason.
 * </p>
 */
@Component
@RequiredArgsConstructor
class JournalAccess {

    private final CampaignRepository campaignRepository;
    private final CampaignService campaignService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Finds the player whose journal is to be read: the current user, or the one a game master names.
     *
     * @param campaignId the ID of the campaign
     * @param asUserId the ID of the player a game master wants to read as, null for a player
     * @param auth the current user
     * @return the viewer, who is never a game master
     * @throws EntityNotFoundException if the user has no access, or is a player and names somebody
     * @throws InvalidFieldException if a game master names nobody, or somebody who isn't a player
     */
    JournalViewer reader(Long campaignId, Long asUserId, Authentication auth) {
        Campaign campaign = campaignRepository.findActiveById(campaignId).orElseThrow(JournalAccess::notFound);
        Long userId = userId(auth);
        if (campaign.isRunBy(userId)) {
            if (asUserId == null || !isPlayer(campaign, asUserId)) {
                throw new InvalidFieldException("as", "must be the ID of a player in this campaign");
            }
            return new JournalViewer(campaignId, asUserId, false);
        }
        if (asUserId != null || !isPlayer(campaign, userId)) {
            throw notFound();
        }
        return new JournalViewer(campaignId, userId, false);
    }

    /**
     * Finds out who the current user is in the campaign.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the viewer, a game master or a player
     * @throws EntityNotFoundException if the user has no access
     */
    JournalViewer member(Long campaignId, Authentication auth) {
        Campaign campaign = campaignRepository.findActiveById(campaignId).orElseThrow(JournalAccess::notFound);
        Long userId = userId(auth);
        if (!campaign.isInvolved(userId)) {
            throw notFound();
        }
        return new JournalViewer(campaignId, userId, campaign.isRunBy(userId));
    }

    /**
     * Makes sure that the current user runs the campaign, for reading.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the viewer, a game master
     * @throws EntityNotFoundException if the user doesn't run the campaign
     */
    JournalViewer gameMaster(Long campaignId, Authentication auth) {
        Campaign campaign = campaignRepository.findActiveById(campaignId).orElseThrow(JournalAccess::notFound);
        return gameMaster(campaign, auth);
    }

    /**
     * Starts a change. Every change to a journal begins with this call, before anything else is
     * loaded: it locks the campaign until the transaction ends, so that changes to one journal happen
     * one after the other, and it announces the change with {@link JournalChanged}.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the viewer, a game master
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws IllegalStateException if the campaign has ended
     */
    JournalViewer gameMasterForChange(Long campaignId, Authentication auth) {
        JournalViewer viewer = gameMasterForLine(campaignId, auth);
        announceChange(campaignId);
        return viewer;
    }

    /**
     * Starts a change like {@link #gameMasterForChange}, but announces nothing. Only for the text of a
     * line: while it is written live, {@link JournalLineTyped} tells of it. For everything else call
     * {@link #announceChange}.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the viewer, a game master
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws IllegalStateException if the campaign has ended
     */
    JournalViewer gameMasterForLine(Long campaignId, Authentication auth) {
        Campaign campaign = campaignRepository.findActiveByIdForUpdate(campaignId)
                .orElseThrow(JournalAccess::notFound);
        JournalViewer viewer = gameMaster(campaign, auth);
        campaignService.validateNotEnded(campaign, "change the journal of");
        return viewer;
    }

    /**
     * Announces that the journal changes in this transaction.
     *
     * @param campaignId the ID of the campaign
     */
    void announceChange(Long campaignId) {
        eventPublisher.publishEvent(new JournalChanged(campaignId));
    }

    /**
     * Finds everyone a page can be for by name: the players who don't also run the campaign.
     *
     * @param campaignId the ID of a campaign the current user runs
     * @return the players by name, ignoring case
     */
    List<User> playersOf(Long campaignId) {
        Campaign campaign = campaignRepository.findActiveById(campaignId).orElseThrow(JournalAccess::notFound);
        return campaign.getPlayers().stream()
                .filter(player -> isPlayer(campaign, player.getId()))
                .sorted(Comparator.comparing(User::getUsername, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Makes the one refusal of the journal. It doesn't say whether the thing exists.
     *
     * @return the exception to throw
     */
    static EntityNotFoundException notFound() {
        return new EntityNotFoundException("Not found");
    }

    private JournalViewer gameMaster(Campaign campaign, Authentication auth) {
        Long userId = userId(auth);
        if (!campaign.isRunBy(userId)) {
            throw notFound();
        }
        return new JournalViewer(campaign.getId(), userId, true);
    }

    /** A player who also runs the campaign counts as a game master. */
    private boolean isPlayer(Campaign campaign, Long userId) {
        return campaign.isPlayer(userId) && !campaign.isRunBy(userId);
    }

    private Long userId(Authentication auth) {
        return ((CustomUserDetails) auth.getPrincipal()).getUserId();
    }
}
