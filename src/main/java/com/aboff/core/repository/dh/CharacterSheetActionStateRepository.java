package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.CharacterSheetActionState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Repository for what characters have recorded for the actions on their cards.
 */
@Repository
public interface CharacterSheetActionStateRepository extends JpaRepository<CharacterSheetActionState, Long> {

    /**
     * Finds what a sheet has recorded for the actions on the given cards.
     *
     * @param characterSheetId the character sheet ID
     * @param cardIds          the cards to look at
     * @return the states, oldest first
     */
    List<CharacterSheetActionState> findByCharacterSheetIdAndCardIdInOrderById(
            Long characterSheetId, Collection<Long> cardIds);

    /**
     * Finds what a sheet has recorded for one action on one card.
     *
     * @param characterSheetId the character sheet ID
     * @param cardId           the card ID
     * @param featureActionId  the action ID
     * @return the state, or empty if nothing is recorded
     */
    Optional<CharacterSheetActionState> findByCharacterSheetIdAndCardIdAndFeatureActionId(
            Long characterSheetId, Long cardId, Long featureActionId);

    /**
     * Finds a sheet's switched-on actions whose card is not in its loadout.
     *
     * @param characterSheetId the character sheet ID
     * @return the states that should be off
     */
    @Query("SELECT s FROM CharacterSheetActionState s WHERE s.characterSheet.id = :characterSheetId "
            + "AND s.active = true AND s.card.id NOT IN ("
            + "SELECT c.domainCard.id FROM CharacterSheetDomainCard c "
            + "WHERE c.characterSheet.id = :characterSheetId AND c.equipped = true)")
    List<CharacterSheetActionState> findActiveOutsideLoadout(@Param("characterSheetId") Long characterSheetId);
}
