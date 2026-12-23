package com.aboff.core.exception;

import lombok.Getter;

/**
 * Exception thrown when a service rejects one field of a request body, for a reason bean
 * validation cannot check. Reported to the client in the same form as a bean validation error.
 * <p>
 * Extends {@link IllegalStateException} because the feature action import catches that type to
 * fail one card and carry on with the rest.
 * </p>
 */
@Getter
public class InvalidFieldException extends IllegalStateException {

    /** The field's path in the request body, e.g. {@code actions[1].label}. */
    private final String field;

    /**
     * Constructs a new exception for the specified field.
     *
     * @param field   the field's path in the request body
     * @param message what is wrong with it
     */
    public InvalidFieldException(String field, String message) {
        super(message);
        this.field = field;
    }
}
