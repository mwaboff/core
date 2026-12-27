package com.aboff.core.model.dto.dh.response.journal;

import com.aboff.core.model.enums.JournalPageKind;

/**
 * Just enough of a page of the journal to link to it.
 *
 * @param id the ID of the page
 * @param kind what the page is about
 * @param title its title
 */
public record JournalPageRefResponse(String id, JournalPageKind kind, String title) {
}
