package com.aboff.core.exception;

/**
 * Exception thrown when a change would reach other readers than its author saw on their screen.
 * Nothing is saved; the client should show who can read it now and let the author decide again.
 */
public class ReadersChangedException extends RuntimeException {

    /**
     * Constructs a new exception with the specified message.
     *
     * @param message the detail message
     */
    public ReadersChangedException(String message) {
        super(message);
    }
}
