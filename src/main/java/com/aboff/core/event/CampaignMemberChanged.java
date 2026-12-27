package com.aboff.core.event;

/**
 * Published inside the transaction in which somebody stops being a player of a campaign, or becomes
 * or stops being one of its game masters. The campaign's lists are already changed.
 *
 * @param campaignId the campaign
 * @param userId the user whose place in it changed
 */
public record CampaignMemberChanged(Long campaignId, Long userId) {
}
