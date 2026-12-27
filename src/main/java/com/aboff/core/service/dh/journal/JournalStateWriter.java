package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.repository.dh.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Consumer;

/**
 * Keeps what is going on in a journal in step with its pages: only what is for everyone can be on the
 * table or written live. Call it only in a transaction that began with
 * {@link JournalAccess#gameMasterForChange}.
 */
@Component
@RequiredArgsConstructor
class JournalStateWriter {

    private final CampaignRepository campaignRepository;
    private final JournalStateRepository stateRepository;
    private final JournalPartRepository partRepository;

    /**
     * Finds the state of a campaign's journal, for changing it.
     *
     * @param campaignId the ID of the campaign
     * @return the stored state, a new one if the campaign had none
     */
    JournalState of(Long campaignId) {
        return stateRepository.findById(campaignId).orElseGet(() -> stateRepository.save(
                JournalState.builder().campaign(campaignRepository.getReferenceById(campaignId)).build()));
    }

    /**
     * Makes the live line an ordinary one. Without any text it is deleted.
     *
     * @param state the state of the journal
     */
    void endLiveLine(JournalState state) {
        JournalPart line = state.getLiveLine();
        clearLiveLine(state);
        if (line != null && line.getBody().isBlank()) {
            partRepository.delete(line);
        }
    }

    /**
     * Takes a page that isn't for everyone any more off the table, and ends the live line on it. The
     * line stays, also without text: its author may still be writing.
     *
     * @param page the page
     */
    void onHidden(JournalPage page) {
        change(page, state -> {
            if (isSame(page, state.getShownPage())) {
                clearTable(state);
            }
            if (isSame(page, state.getRunningPage())) {
                clearLiveLine(state);
            }
        });
    }

    /**
     * Ends the live line if it isn't for everyone any more.
     *
     * @param part the line, or any other part
     */
    void onHidden(JournalPart part) {
        change(part.getPage(), state -> {
            if (isLiveLine(state, part)) {
                clearLiveLine(state);
            }
        });
    }

    /**
     * Says whether a line is the one that is written live, also after a pause.
     *
     * @param state the state of the journal
     * @param line the line
     * @return true if it is
     */
    boolean isLiveLine(JournalState state, JournalPart line) {
        return state.getLiveLine() != null && state.getLiveLine().getId().equals(line.getId());
    }

    /**
     * Leaves nothing on the table.
     *
     * @param state the state of the journal
     */
    void clearTable(JournalState state) {
        state.setShownPage(null);
        state.setShownAt(null);
    }

    /**
     * Makes the live line an ordinary one, whatever its text is.
     *
     * @param state the state of the journal
     */
    void clearLiveLine(JournalState state) {
        state.setLiveLine(null);
        state.setLiveAt(null);
    }

    private void change(JournalPage page, Consumer<JournalState> change) {
        stateRepository.findById(page.getCampaign().getId()).ifPresent(change);
    }

    private boolean isSame(JournalPage page, JournalPage other) {
        return other != null && other.getId().equals(page.getId());
    }
}
