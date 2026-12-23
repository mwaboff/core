package com.aboff.core.exception;

/**
 * Exception thrown when a save started from an old copy of something that has changed since.
 * Nothing is saved; the client should load the current state before trying again.
 */
public class EditConflictException extends RuntimeException {

    /**
     * Constructs a new exception with the specified message.
     *
     * @param message the detail message
     */
    public EditConflictException(String message) {
        super(message);
    }
}
