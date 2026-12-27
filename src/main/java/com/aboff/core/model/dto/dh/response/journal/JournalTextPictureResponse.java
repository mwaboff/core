package com.aboff.core.model.dto.dh.response.journal;

/**
 * A picture that stands in a text, with just enough to make room for it. It has no title, for game
 * masters either.
 *
 * @param id the ID of the picture
 * @param width the width of the large file in pixels
 * @param height the height of the large file in pixels
 */
public record JournalTextPictureResponse(String id, int width, int height) {
}
