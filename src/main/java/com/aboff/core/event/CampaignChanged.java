package com.aboff.core.event;

/**
 * Published inside the transaction that changes a campaign's name, its characters or its Fear, or that
 * ends or deletes it. For its players and game masters there is {@link CampaignMemberChanged}. A character
 * who is submitted, approved or rejected isn't announced: nobody listens for it yet.
 *
 * @param campaignId the campaign
 */
public record CampaignChanged(Long campaignId) {
}
