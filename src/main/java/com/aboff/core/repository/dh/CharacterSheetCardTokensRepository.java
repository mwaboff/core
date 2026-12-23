package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository for the tokens characters have on their cards.
 */
@Repository
public interface CharacterSheetCardTokensRepository extends JpaRepository<CharacterSheetCardTokens, Long> {

    /**
     * Finds the tokens a sheet has on the given cards.
     *
     * @param characterSheetId the character sheet ID
     * @param cardIds          the cards to look at
     * @return the token counts, oldest first
     */
    List<CharacterSheetCardTokens> findByCharacterSheetIdAndCardIdInOrderById(
            Long characterSheetId, Collection<Long> cardIds);

    /**
     * Finds the tokens a sheet has on one card.
     *
     * @param characterSheetId the character sheet ID
     * @param cardId           the card ID
     * @return the token count, or empty if nothing is recorded
     */
    Optional<CharacterSheetCardTokens> findByCharacterSheetIdAndCardId(Long characterSheetId, Long cardId);
}
