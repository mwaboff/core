package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.CardTokensDto;
import com.aboff.core.model.dto.dh.FeatureActionStateDto;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetActionState;
import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.repository.dh.CharacterSheetActionStateRepository;
import com.aboff.core.repository.dh.CharacterSheetCardTokensRepository;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;

/**
 * Reads and saves what a character has recorded on their domain cards: uses spent, actions
 * switched on, and tokens. Callers check that the user may change the sheet.
 */
@Service
@RequiredArgsConstructor
public class CharacterSheetCardStateService {

    private final CharacterSheetActionStateRepository actionStateRepository;
    private final CharacterSheetCardTokensRepository cardTokensRepository;

    /**
     * Finds what a sheet has recorded for the actions on the given cards.
     *
     * @param sheetId the character sheet ID
     * @param cardIds the cards the character holds
     * @return one entry per action with something recorded
     */
    @Transactional(readOnly = true)
    public List<FeatureActionStateDto> getActionStates(Long sheetId, Collection<Long> cardIds) {
        return actionStateRepository.findByCharacterSheetIdAndCardIdInOrderById(sheetId, cardIds).stream()
                .map(state -> FeatureActionStateDto.builder()
                        .cardId(state.getCard().getId())
                        .actionId(state.getFeatureAction().getId())
                        .used(state.getUsed())
                        .active(state.getActive())
                        .build())
                .toList();
    }

    /**
     * Finds the tokens a sheet has on the given cards.
     *
     * @param sheetId the character sheet ID
     * @param cardIds the cards the character holds
     * @return one entry per card with something recorded
     */
    @Transactional(readOnly = true)
    public List<CardTokensDto> getCardTokens(Long sheetId, Collection<Long> cardIds) {
        return cardTokensRepository.findByCharacterSheetIdAndCardIdInOrderById(sheetId, cardIds).stream()
                .map(state -> CardTokensDto.builder()
                        .cardId(state.getCard().getId())
                        .tokens(state.getTokens())
                        .build())
                .toList();
    }

    /**
     * Saves the given entries and leaves everything else the sheet has recorded as it is. The
     * sheet must already have its new loadout, and its row must be locked, so that two first saves
     * for the same card can't both insert.
     *
     * @param sheet        the character sheet
     * @param actionStates the action entries to save, or null for none
     * @param cardTokens   the token entries to save, or null for none
     * @throws EntityNotFoundException if the sheet doesn't hold a card, or an action isn't on it
     * @throws IllegalStateException   if an action can't take the values sent for it
     */
    @Transactional
    public void save(CharacterSheet sheet, List<FeatureActionStateDto> actionStates, List<CardTokensDto> cardTokens) {
        if (actionStates != null) {
            actionStates.forEach(entry -> saveActionState(sheet, entry));
        }
        if (cardTokens != null) {
            cardTokens.forEach(entry -> saveCardTokens(sheet, entry));
        }
    }

    /**
     * Switches off every action whose card is not in the sheet's loadout, keeping its uses and the
     * card's tokens. Call it after any change to the loadout.
     *
     * @param sheetId the character sheet ID
     */
    @Transactional
    public void switchOffOutsideLoadout(Long sheetId) {
        actionStateRepository.findActiveOutsideLoadout(sheetId).forEach(state -> state.setActive(false));
    }

    private void saveActionState(CharacterSheet sheet, FeatureActionStateDto entry) {
        CharacterSheetDomainCard heldCard = findHeldCard(sheet, entry.getCardId());
        FeatureAction action = heldCard.getDomainCard().getFeatures().stream()
                .flatMap(feature -> feature.getActions().stream())
                .filter(candidate -> candidate.getId().equals(entry.getActionId()))
                .findFirst()
                .orElseThrow(() -> new EntityNotFoundException(
                        "Action " + entry.getActionId() + " is not on card " + entry.getCardId()));
        requireAllowed(entry, action, heldCard);

        CharacterSheetActionState state = actionStateRepository
                .findByCharacterSheetIdAndCardIdAndFeatureActionId(sheet.getId(), entry.getCardId(), action.getId())
                .orElseGet(() -> CharacterSheetActionState.builder()
                        .characterSheet(sheet).card(heldCard.getDomainCard()).featureAction(action).build());
        if (entry.getUsed() != null) {
            state.setUsed(entry.getUsed());
        }
        if (entry.getActive() != null) {
            state.setActive(entry.getActive());
        }
        actionStateRepository.save(state);
    }

    private void saveCardTokens(CharacterSheet sheet, CardTokensDto entry) {
        CharacterSheetDomainCard heldCard = findHeldCard(sheet, entry.getCardId());
        CharacterSheetCardTokens state = cardTokensRepository
                .findByCharacterSheetIdAndCardId(sheet.getId(), entry.getCardId())
                .orElseGet(() -> CharacterSheetCardTokens.builder()
                        .characterSheet(sheet).card(heldCard.getDomainCard()).build());
        state.setTokens(entry.getTokens());
        cardTokensRepository.save(state);
    }

    private CharacterSheetDomainCard findHeldCard(CharacterSheet sheet, Long cardId) {
        return sheet.getCharacterSheetDomainCards().stream()
                .filter(heldCard -> heldCard.getDomainCard().getId().equals(cardId))
                .findFirst()
                .orElseThrow(() -> new EntityNotFoundException(
                        "Character sheet " + sheet.getId() + " does not hold domain card " + cardId));
    }

    private void requireAllowed(FeatureActionStateDto entry, FeatureAction action, CharacterSheetDomainCard heldCard) {
        if (entry.getUsed() != null) {
            if (action.getUsesMax() == null && action.getUsesMaxExpression() == null) {
                throw new IllegalStateException("Action " + action.getId() + " has no use limit");
            }
            if (action.getUsesMax() != null && entry.getUsed() > action.getUsesMax()) {
                throw new IllegalStateException(
                        "Action " + action.getId() + " has only " + action.getUsesMax() + " use(s)");
            }
        }
        if (entry.getActive() != null && action.getActionType() != FeatureActionType.TOGGLE) {
            throw new IllegalStateException("Action " + action.getId() + " cannot be switched on or off");
        }
        if (Boolean.TRUE.equals(entry.getActive()) && !heldCard.getEquipped()) {
            throw new IllegalStateException("Action " + action.getId() + " cannot be switched on while card "
                    + entry.getCardId() + " is in the vault");
        }
    }
}
