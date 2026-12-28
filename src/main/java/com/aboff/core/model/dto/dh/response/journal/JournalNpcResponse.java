package com.aboff.core.model.dto.dh.response.journal;

/**
 * An NPC of the campaign, for game masters only.
 *
 * @param sheetId the ID of the character sheet
 * @param name the NPC's name
 */
public record JournalNpcResponse(Long sheetId, String name) {
}
