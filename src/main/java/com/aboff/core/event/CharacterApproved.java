package com.aboff.core.event;

/**
 * Published inside the transaction that brings a character into a campaign, which is locked by then.
 *
 * @param campaignId the ID of the campaign
 * @param sheetId the ID of the character sheet
 * @param name the character's name, which the campaign may know from before under an older one
 */
public record CharacterApproved(Long campaignId, Long sheetId, String name) {
}
