package com.aboff.core.model.dto.dh.response.journal;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A picture of the journal. The files are at {@code /journal/pictures/{id}}.
 *
 * @param id the ID of the picture
 * @param title the game master's name for it, can be empty; left out for readers
 * @param width the width of the large file in pixels
 * @param height the height of the large file in pixels
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record JournalPictureResponse(String id, String title, int width, int height) {
}
