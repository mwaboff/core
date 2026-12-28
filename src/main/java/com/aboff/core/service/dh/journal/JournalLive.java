package com.aboff.core.service.dh.journal;

import com.aboff.core.event.CampaignChanged;
import com.aboff.core.event.CampaignMemberChanged;
import com.aboff.core.event.JournalChanged;
import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.model.dto.dh.response.journal.JournalLineMessage;
import com.aboff.core.service.live.LiveConnections;
import com.aboff.core.service.live.LiveFeature;
import com.aboff.core.service.live.LiveMessage;
import com.aboff.core.service.live.LiveTopic;
import com.aboff.core.service.live.LiveView;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Lets pages listen to the journal of a campaign, under {@code journal:} and the campaign's ID.
 */
@Component
@RequiredArgsConstructor
class JournalLive implements LiveFeature {

    private static final String NAME = "journal";

    private final JournalStatusService statusService;
    private final LiveConnections liveConnections;

    /**
     * Returns the topic of a journal.
     *
     * @param campaignId the ID of the campaign
     * @return the topic
     */
    static LiveTopic topic(Long campaignId) {
        return new LiveTopic(NAME, campaignId);
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public LiveView look(Long campaignId, Authentication auth) {
        return statusService.getStreamState(campaignId, auth);
    }

    /**
     * Lets everyone who listens to a journal look again.
     *
     * @param event the campaign
     */
    @EventListener
    void onJournalChanged(JournalChanged event) {
        liveConnections.look(topic(event.campaignId()));
    }

    /**
     * Lets everyone look again when something about the campaign has changed that the journal shows, or that
     * decides who has access.
     *
     * @param event the campaign
     */
    @EventListener
    void onCampaignChanged(CampaignChanged event) {
        liveConnections.look(topic(event.campaignId()));
    }

    /**
     * Lets the others look again when somebody's place in the campaign has changed.
     *
     * @param event the campaign
     */
    @EventListener
    void onMemberChanged(CampaignMemberChanged event) {
        liveConnections.look(topic(event.campaignId()));
    }

    /**
     * Passes on the text of a line that everyone reads while it is written.
     *
     * @param event the line
     */
    @EventListener
    void onLineTyped(JournalLineTyped event) {
        liveConnections.pass(topic(event.campaignId()), LiveMessage.latest("line", event.lineId(), event.step(),
                new JournalLineMessage(event.pageId(), event.lineId(), event.text(), event.isLive())));
    }
}
