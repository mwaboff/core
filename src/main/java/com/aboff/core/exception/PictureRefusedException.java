package com.aboff.core.exception;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * Exception thrown when a picture somebody sent isn't kept. Nothing of it is stored.
 */
@Getter
public class PictureRefusedException extends RuntimeException {

    /** Why a picture isn't kept, and how the client is told. */
    @Getter
    @RequiredArgsConstructor
    public enum Reason {
        TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Picture Too Large", "The file is too large"),
        NOT_A_PICTURE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Not A Picture",
                "The file is not a JPEG, is damaged, or has too many pixels"),
        CAMPAIGN_FULL(HttpStatus.INSUFFICIENT_STORAGE, "Campaign Full", "The campaign has no room for more pictures"),
        SERVER_FULL(HttpStatus.INSUFFICIENT_STORAGE, "Server Full", "The server has no room for more pictures");

        private final HttpStatus status;
        private final String error;
        private final String message;
    }

    private final Reason reason;

    /**
     * Constructs a new exception for the specified reason.
     *
     * @param reason why the picture isn't kept
     */
    public PictureRefusedException(Reason reason) {
        super(reason.getMessage());
        this.reason = reason;
    }
}
