package com.aboff.core.exception;

import com.aboff.core.model.dto.response.ErrorResponse;
import com.aboff.core.model.dto.response.ValidationErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Global exception handler for the application.
 * Handles specific exceptions and standardizing error responses.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handles UserAlreadyExistsException.
     * Returns 409 Conflict.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(UserAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleUserAlreadyExists(
            UserAlreadyExistsException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.CONFLICT.value())
                .error("User Already Exists")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    /**
     * Handles UserNotFoundException.
     * Returns 404 Not Found.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(
            UserNotFoundException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.NOT_FOUND.value())
                .error("User Not Found")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    /**
     * Handles EntityNotFoundException from JPA.
     * Returns 404 Not Found.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(jakarta.persistence.EntityNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleEntityNotFound(
            jakarta.persistence.EntityNotFoundException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.NOT_FOUND.value())
                .error("Entity Not Found")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error);
    }

    /**
     * Handles IllegalStateException.
     * Returns 400 Bad Request.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(
            IllegalStateException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Invalid Operation")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(error);
    }

    /**
     * Handles a database constraint violation.
     * Returns 409 Conflict.
     * <p>
     * The case this exists for is the unique index behind the feature find-or-create key
     * ({@code uq_features_dedupe_key}). Two requests carrying the same inline feature can both
     * find nothing and both try to insert; the index lets one win. Losing is transient and the
     * request is safe to retry, because the retry's lookup finds the winner's row — a 409 says
     * that, where the previous opaque 500 did not. Recovering in-process is not possible: a
     * constraint violation aborts the surrounding Postgres transaction.
     * </p>
     * <p>
     * Any other constraint violation reaching here is a bug, so the cause is logged in full.
     * Rules the caller can be told about ahead of time are checked in the service instead —
     * see {@code ItemAccessService.validateOfficialHasExpansion}.
     * </p>
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex,
            HttpServletRequest request) {
        log.warn("Constraint violation on {} {}: {}",
                request.getMethod(), request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.CONFLICT.value())
                .error("Conflict")
                .message("The request conflicted with existing data. If you were creating or "
                        + "editing content, retry the request.")
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    /**
     * Handles BadCredentialsException.
     * Returns 401 Unauthorized.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(
            BadCredentialsException ex,
            HttpServletRequest request) {
        // Generic error message to prevent username enumeration
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.UNAUTHORIZED.value())
                .error("Invalid Credentials")
                .message("Invalid username or password")
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(error);
    }

    /**
     * Handles InsufficientPermissionsException.
     * Returns 403 Forbidden.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(InsufficientPermissionsException.class)
    public ResponseEntity<ErrorResponse> handleInsufficientPermissions(
            InsufficientPermissionsException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.FORBIDDEN.value())
                .error("Insufficient Permissions")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    /**
     * Handles AccessDeniedException from Spring Security.
     * Returns 403 Forbidden.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(
            AccessDeniedException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.FORBIDDEN.value())
                .error("Access Denied")
                .message("You do not have permission to access this resource")
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(error);
    }

    /**
     * Handles validation errors (MethodArgumentNotValidException).
     * Returns 400 Bad Request with field errors.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ValidationErrorResponse> handleValidationErrors(
            MethodArgumentNotValidException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = new HashMap<>();

        ex.getBindingResult().getAllErrors().forEach(error -> {
            if (error instanceof FieldError fieldError) {
                String fieldName = fieldError.getField();
                String errorMessage = fieldError.getDefaultMessage();
                fieldErrors.put(fieldName, errorMessage);
            } else {
                String objectName = error.getObjectName();
                String errorMessage = error.getDefaultMessage();
                fieldErrors.put(objectName, errorMessage);
            }
        });

        log.warn("Validation failed on {}: {}", request.getRequestURI(), fieldErrors);

        ValidationErrorResponse errorResponse = ValidationErrorResponse.builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Validation Failed")
                .fieldErrors(fieldErrors)
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    /**
     * Handles HandlerMethodValidationException (Spring 6+).
     * Thrown for @Valid on list/collection @RequestBody parameters.
     * Returns 400 Bad Request with field errors.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ValidationErrorResponse> handleHandlerMethodValidation(
            HandlerMethodValidationException ex,
            HttpServletRequest request) {
        Map<String, String> fieldErrors = new HashMap<>();

        ex.getParameterValidationResults().forEach(result -> {
            String prefix = result.getContainerIndex() != null ? "[" + result.getContainerIndex() + "]." : "";
            result.getResolvableErrors().forEach(error -> {
                if (error instanceof FieldError fieldError) {
                    fieldErrors.put(prefix + fieldError.getField(), fieldError.getDefaultMessage());
                } else {
                    fieldErrors.put(prefix + error.getClass().getSimpleName(), error.getDefaultMessage());
                }
            });
        });

        log.warn("Validation failed on {}: {}", request.getRequestURI(), fieldErrors);

        ValidationErrorResponse errorResponse = ValidationErrorResponse.builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Validation Failed")
                .fieldErrors(fieldErrors)
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    /**
     * Handles a request body that cannot be read: broken JSON, or a value of the wrong type.
     * Returns 400 Bad Request, naming the field when there is one. The exception's own text goes
     * to the log only, because it quotes the request and names internal classes.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("Unreadable body on {}: {}", request.getRequestURI(), ex.getMessage());

        if (ex.getCause() instanceof DatabindException cause && !cause.getPath().isEmpty()) {
            return ResponseEntity.badRequest().body(ValidationErrorResponse.builder()
                    .status(HttpStatus.BAD_REQUEST.value())
                    .error("Validation Failed")
                    .fieldErrors(Map.of(toFieldName(cause.getPath()), "is not a valid value"))
                    .path(request.getRequestURI())
                    .timestamp(LocalDateTime.now())
                    .build());
        }
        return invalidRequest("The request body is missing or is not valid JSON", request);
    }

    /**
     * Handles a missing query parameter.
     * Returns 400 Bad Request.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return invalidRequest("Parameter '" + ex.getParameterName() + "' is required", request);
    }

    private static ResponseEntity<ErrorResponse> invalidRequest(String message, HttpServletRequest request) {
        return ResponseEntity.badRequest().body(ErrorResponse.builder()
                .status(HttpStatus.BAD_REQUEST.value())
                .error("Invalid Request")
                .message(message)
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build());
    }

    /** Writes a JSON path the way validation errors do, e.g. {@code actions[0].label}. */
    private static String toFieldName(List<JacksonException.Reference> path) {
        StringBuilder name = new StringBuilder();
        for (JacksonException.Reference part : path) {
            if (part.getPropertyName() == null) {
                name.append('[').append(part.getIndex()).append(']');
            } else {
                name.append(name.isEmpty() ? "" : ".").append(part.getPropertyName());
            }
        }
        return name.toString();
    }

    /**
     * Handles generic unhandled exceptions.
     * Returns 500 Internal Server Error.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGenericException(
            Exception ex,
            HttpServletRequest request) {
        // Log the full exception for debugging
        log.error("Unexpected error on path {}: {}", request.getRequestURI(), ex.getMessage(), ex);

        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .error("Internal Server Error")
                .message("An unexpected error occurred. Please try again later.")
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(error);
    }
}
