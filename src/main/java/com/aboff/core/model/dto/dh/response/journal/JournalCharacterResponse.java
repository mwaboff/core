package com.aboff.core.model.dto.dh.response.journal;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A player character of the campaign, as the journal shows it to everyone in the campaign.
 *
 * @param sheetId the ID of the character sheet
 * @param name the character's name
 * @param ancestry the ancestry; several are joined with " / "
 * @param community the community; several are joined with " / "
 * @param className the class; several are joined with " / "
 * @param level the level
 * @param pageId the ID of the character's page, only in the list of characters and only if the reader
 *               may see that page
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalCharacterResponse(
        Long sheetId,
        String name,
        String ancestry,
        String community,
        String className,
        Integer level,
        String pageId) {

    /**
     * Makes a copy with a page.
     *
     * @param pageId the ID of the page, or null for none
     * @return the same character with this page
     */
    public JournalCharacterResponse withPageId(String pageId) {
        return new JournalCharacterResponse(sheetId, name, ancestry, community, className, level, pageId);
    }
}
