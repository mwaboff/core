package com.aboff.core.model.dto.dh.response.journal;

/**
 * A picture of the journal. The files are at {@code /journal/pictures/{id}}.
 *
 * @param id the ID of the picture
 * @param title what it shows, can be empty
 * @param width the width of the large file in pixels
 * @param height the height of the large file in pixels
 */
public record JournalPictureResponse(String id, String title, int width, int height) {
}
