package com.aboff.core.event;

/**
 * Published inside the transaction that gives a character another name, or that brings a character
 * into a campaign, which may know it by an older one.
 *
 * @param sheetId the ID of the character sheet
 * @param name the new name
 */
public record CharacterRenamed(Long sheetId, String name) {
}
