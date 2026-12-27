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
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import tools.jackson.core.JacksonException;

import java.time.LocalDateTime;
import java.util.HashMap;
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
     * Handles EditConflictException.
     * Returns 409 Conflict.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(EditConflictException.class)
    public ResponseEntity<ErrorResponse> handleEditConflict(
            EditConflictException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.CONFLICT.value())
                .error("Edit Conflict")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    /**
     * Handles ReadersChangedException.
     * Returns 409 Conflict.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(ReadersChangedException.class)
    public ResponseEntity<ErrorResponse> handleReadersChanged(
            ReadersChangedException ex,
            HttpServletRequest request) {
        ErrorResponse error = ErrorResponse.builder()
                .status(HttpStatus.CONFLICT.value())
                .error("Readers Changed")
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error);
    }

    /**
     * Handles PictureRefusedException.
     * Returns the status that belongs to the reason: 413, 415 or 507.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(PictureRefusedException.class)
    public ResponseEntity<ErrorResponse> handlePictureRefused(
            PictureRefusedException ex,
            HttpServletRequest request) {
        PictureRefusedException.Reason reason = ex.getReason();
        ErrorResponse error = ErrorResponse.builder()
                .status(reason.getStatus().value())
                .error(reason.getError())
                .message(ex.getMessage())
                .path(request.getRequestURI())
                .timestamp(LocalDateTime.now())
                .build();
        return ResponseEntity.status(reason.getStatus()).body(error);
    }

    /**
     * Handles MaxUploadSizeExceededException: the server stopped reading a file that is too large.
     * Pictures are the only files anybody sends. Returns 413.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the error response entity
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadTooLarge(
            MaxUploadSizeExceededException ex,
            HttpServletRequest request) {
        return handlePictureRefused(
                new PictureRefusedException(PictureRefusedException.Reason.TOO_LARGE), request);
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

        return validationFailed(fieldErrors, request);
    }

    /**
     * Handles InvalidFieldException.
     * Returns 400 Bad Request with the one field error.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(InvalidFieldException.class)
    public ResponseEntity<ValidationErrorResponse> handleInvalidField(
            InvalidFieldException ex,
            HttpServletRequest request) {
        return validationFailed(Map.of(ex.getField(), ex.getMessage()), request);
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

        return validationFailed(fieldErrors, request);
    }

    /**
     * Handles HttpMessageNotReadableException: a body that is missing, is not JSON, or holds a
     * value its field cannot take, such as an unknown enum name.
     * Returns 400 Bad Request naming the field, or {@code body} if there is no one field to name.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ValidationErrorResponse> handleUnreadableBody(
            HttpMessageNotReadableException ex,
            HttpServletRequest request) {
        StringBuilder field = new StringBuilder();
        if (ex.getCause() instanceof JacksonException cause) {
            for (JacksonException.Reference part : cause.getPath()) {
                if (part.getPropertyName() == null) {
                    field.append('[').append(part.getIndex()).append(']');
                } else {
                    field.append(field.isEmpty() ? "" : ".").append(part.getPropertyName());
                }
            }
        }
        return validationFailed(
                Map.of(field.isEmpty() ? "body" : field.toString(), "missing or not a valid value"), request);
    }

    /**
     * Handles MissingServletRequestParameterException.
     * Returns 400 Bad Request naming the query parameter.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ValidationErrorResponse> handleMissingParameter(
            MissingServletRequestParameterException ex,
            HttpServletRequest request) {
        return validationFailed(Map.of(ex.getParameterName(), "query parameter is required"), request);
    }

    /**
     * Handles MissingServletRequestPartException: a form without one of its files.
     * Returns 400 Bad Request naming the file.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<ValidationErrorResponse> handleMissingFile(
            MissingServletRequestPartException ex,
            HttpServletRequest request) {
        return validationFailed(Map.of(ex.getRequestPartName(), "file is required"), request);
    }

    /**
     * Handles MultipartException: a body that should be a form with files and isn't, or that stops in
     * the middle.
     * Returns 400 Bad Request.
     *
     * @param ex      the exception
     * @param request the HTTP request
     * @return the validation error response entity
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ValidationErrorResponse> handleUnreadableForm(
            MultipartException ex,
            HttpServletRequest request) {
        return validationFailed(Map.of("body", "missing or not a valid form"), request);
    }

    private ResponseEntity<ValidationErrorResponse> validationFailed(
            Map<String, String> fieldErrors, HttpServletRequest request) {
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
     * Handles AsyncRequestNotUsableException: the client went away while the answer was being sent, for
     * example from a page with large pictures. Nobody is left to answer.
     *
     * @param ex      the exception
     * @param request the HTTP request
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleClientGone(
            AsyncRequestNotUsableException ex,
            HttpServletRequest request) {
        log.debug("Client left before the answer to {} was complete: {}", request.getRequestURI(), ex.getMessage());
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
