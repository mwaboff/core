package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.request.journal.JournalPingRequest;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.dh.CampaignService;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.OwnerRow;
import com.aboff.core.service.live.LiveConnections;
import com.aboff.core.service.live.LiveMessage;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;

/**
 * Lets players and game masters point at a spot on a map. Nothing is stored: whoever listens gets the
 * ping now or never.
 */
@Service
@RequiredArgsConstructor
public class JournalPingService {

    private static final String GAME_MASTER = "GM";

    /** Later nobody would know what was meant. */
    private static final Duration KEEP_PING = Duration.ofSeconds(3);

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalPingLimit pingLimit;
    private final LiveConnections liveConnections;
    private final JournalCharacterRepository characterRepository;
    private final CampaignRepository campaignRepository;
    private final CampaignService campaignService;
    private final UserRepository userRepository;

    /**
     * Points at a spot, for everyone who sees the map. If the user has pinged too often just now, nothing
     * happens.
     *
     * @param campaignId the ID of the campaign
     * @param mapId the ID of the page of the map
     * @param request the spot
     * @param auth the current user
     * @throws EntityNotFoundException if the user has no access, or sees no such map
     * @throws IllegalStateException if the campaign has ended
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void ping(Long campaignId, String mapId, JournalPingRequest request, Authentication auth) {
        JournalViewer viewer = journalAccess.member(campaignId, auth);
        if (!journalVisibility.isMapVisible(viewer, mapId)) {
            throw JournalAccess.notFound();
        }
        Campaign campaign = campaignRepository.getReferenceById(campaignId);
        campaignService.validateNotEnded(campaign, "ping on a map of");
        if (pingLimit.allows(viewer.userId(), System.nanoTime())) {
            JournalPingMessage ping = new JournalPingMessage(mapId, request.x(), request.y(), nameOf(viewer));
            liveConnections.pass(JournalLive.topic(campaignId), LiveMessage.moment("ping", ping, KEEP_PING));
        }
    }

    /** The one character somebody plays here says best who they are. */
    private String nameOf(JournalViewer viewer) {
        if (viewer.isGameMaster()) {
            return GAME_MASTER;
        }
        List<String> characters = characterRepository.findOwners(viewer.campaignId()).stream()
                .filter(character -> character.ownerId().equals(viewer.userId()))
                .map(OwnerRow::name)
                .toList();
        return characters.size() == 1
                ? characters.getFirst()
                : userRepository.getReferenceById(viewer.userId()).getUsername();
    }
}
