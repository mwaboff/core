package com.aboff.core.event;

/**
 * Published inside the transaction that saves a line which every player reads while it is written.
 * Whatever is in here is for every player of the campaign.
 * <p>
 * After the transaction two of these can overtake each other, so whoever passes them on has to drop
 * one with a lower {@code step} than the last one of the same line.
 * </p>
 *
 * @param campaignId the campaign
 * @param pageId the page of the running session
 * @param lineId the line
 * @param text all of its text, without any reference to a page or picture
 * @param isLive false with the last change, after which the line is an ordinary one
 * @param step the number of the change
 */
public record JournalLineTyped(Long campaignId, String pageId, String lineId, String text, boolean isLive, int step) {
}
