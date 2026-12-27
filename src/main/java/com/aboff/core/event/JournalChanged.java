package com.aboff.core.event;

/**
 * Published inside the transaction that changes a campaign's journal. Whether a certain reader's
 * journal changed is for the listener to find out.
 *
 * @param campaignId the campaign whose journal changes
 */
public record JournalChanged(Long campaignId) {
}
