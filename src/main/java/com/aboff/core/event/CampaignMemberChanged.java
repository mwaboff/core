package com.aboff.core.event;

/**
 * Published inside the transaction in which somebody becomes or stops being a player of a campaign,
 * or one of its game masters. The campaign's lists are already changed.
 *
 * @param campaignId the campaign
 * @param userId the user whose place in it changed
 */
public record CampaignMemberChanged(Long campaignId, Long userId) {
}
