package com.aboff.core.model.dto.dh.response.journal;

/**
 * A picture that stands in a text, with just enough to make room for it. Its title is left out: it is
 * the game master's name for the picture, and the text says other words.
 *
 * @param id the ID of the picture
 * @param width the width of the large file in pixels
 * @param height the height of the large file in pixels
 */
public record JournalTextPictureResponse(String id, int width, int height) {
}
