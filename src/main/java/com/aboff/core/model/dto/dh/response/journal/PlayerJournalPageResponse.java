package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * A page of the journal as one player sees it.
 *
 * @param id the ID of the page
 * @param kind what the page is about
 * @param title its title
 * @param summary the line under the title
 * @param session the session, only on a {@code SESSION} page
 * @param character the player character, only on a {@code CHARACTER} page
 * @param forYou whether the page is for some players only, this one among them
 * @param parts the parts the player may see, in order
 * @param mentionedIn the other pages with a link to this one that the player may see
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlayerJournalPageResponse(
        String id,
        JournalPageKind kind,
        String title,
        String summary,
        JournalSessionResponse session,
        JournalCharacterResponse character,
        boolean forYou,
        List<Part> parts,
        List<JournalPageRefResponse> mentionedIn) {

    /**
     * A part of the page.
     *
     * @param id the ID of the part
     * @param heading its heading
     * @param text its text as Markdown, to be escaped when shown
     * @param forYou whether the part is for some of the page's readers only, this one among them
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Part(String id, String heading, String text, boolean forYou) {
    }
}
