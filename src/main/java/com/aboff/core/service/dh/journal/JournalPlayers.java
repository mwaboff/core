package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.OwnerRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

/**
 * Lists the players of a campaign as its game masters see them in the journal.
 */
@Component
@RequiredArgsConstructor
class JournalPlayers {

    private final JournalAccess journalAccess;
    private final JournalCharacterRepository characterRepository;

    /**
     * Finds everyone a page can be for by name, with their characters.
     *
     * @param campaignId the ID of a campaign the current user runs
     * @return the players by name
     */
    List<GmJournalResponse.Player> of(Long campaignId) {
        Map<Long, List<String>> characterNames = characterRepository.findOwners(campaignId).stream()
                .collect(groupingBy(OwnerRow::ownerId, mapping(OwnerRow::name, toList())));
        return journalAccess.playersOf(campaignId).stream()
                .map(player -> new GmJournalResponse.Player(player.getId(), player.getUsername(),
                        characterNames.getOrDefault(player.getId(), List.of())))
                .toList();
    }
}
