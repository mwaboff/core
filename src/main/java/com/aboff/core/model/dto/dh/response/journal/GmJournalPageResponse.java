package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * A page of the journal for game masters, with everything on it and who it is for.
 *
 * @param id the ID of the page
 * @param version to be sent back when the page is saved
 * @param kind what the page is about
 * @param title its title
 * @param summary the line under the title
 * @param session the session, only on a {@code SESSION} page
 * @param character the player character, only on a {@code CHARACTER} page
 * @param npc the NPC, only on a {@code PERSON} page
 * @param audience who the page is for
 * @param parts all parts in order
 * @param mentionedIn the other pages with a link to this one
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record GmJournalPageResponse(
        String id,
        Integer version,
        JournalPageKind kind,
        String title,
        String summary,
        JournalSessionResponse session,
        JournalCharacterResponse character,
        JournalNpcResponse npc,
        JournalAudienceDto audience,
        List<Part> parts,
        List<JournalPageRefResponse> mentionedIn) {

    /**
     * A part of the page.
     *
     * @param id the ID of the part
     * @param heading its heading
     * @param text its text as typed, to be escaped when shown
     * @param audience who the part is for among those who have the page
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Part(String id, String heading, String text, JournalAudienceDto audience) {
    }
}
