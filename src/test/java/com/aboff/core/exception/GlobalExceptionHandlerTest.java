package com.aboff.core.exception;

import com.aboff.core.model.dto.response.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link GlobalExceptionHandler}.
 * <p>
 * Covers the constraint-violation mapping. The unique index behind the feature find-or-create
 * key is what stops two concurrent requests from both inserting the same row, and the losing
 * request needs an answer it can act on: a 409 says the conflict is transient and the request
 * can be retried, where the previous unhandled 500 said nothing.
 * </p>
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", uri);
        request.setRequestURI(uri);
        return request;
    }

    @Test
    void handleEditConflict_ReturnsConflictInTheUsualErrorShape() {
        ResponseEntity<ErrorResponse> response = handler.handleEditConflict(
                new EditConflictException("changed somewhere else"),
                request("/api/dh/campaigns/1/gm-notes"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(409);
        assertThat(response.getBody().getError()).isEqualTo("Edit Conflict");
        assertThat(response.getBody().getMessage()).isEqualTo("changed somewhere else");
        assertThat(response.getBody().getPath()).isEqualTo("/api/dh/campaigns/1/gm-notes");
    }

    @ParameterizedTest
    @CsvSource({"TOO_LARGE, 413, Picture Too Large", "NOT_A_PICTURE, 415, Not A Picture",
            "CAMPAIGN_FULL, 507, Campaign Full", "SERVER_FULL, 507, Server Full"})
    void handlePictureRefused_SaysWhy(PictureRefusedException.Reason reason, int status, String error) {
        ResponseEntity<ErrorResponse> response = handler.handlePictureRefused(
                new PictureRefusedException(reason), request("/pictures"));

        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getStatus()).isEqualTo(status);
        assertThat(response.getBody().getError()).isEqualTo(error);
        assertThat(response.getBody().getMessage()).isNotBlank();
    }

    @Test
    void handleUploadTooLarge_IsTheSameAsAPictureTooLarge() {
        ResponseEntity<ErrorResponse> response = handler.handleUploadTooLarge(
                new MaxUploadSizeExceededException(1), request("/pictures"));

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getError()).isEqualTo("Picture Too Large");
    }

    @Test
    void handleDataIntegrityViolation_ReturnsConflict() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("duplicate key value violates unique constraint"),
                request("/api/dh/weapons/custom"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void handleDataIntegrityViolation_TellsTheCallerToRetry() {
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("duplicate key value violates unique constraint"),
                request("/api/dh/weapons/custom"));

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).contains("retry");
    }

    @Test
    void handleDataIntegrityViolation_DoesNotLeakTheConstraintNameToTheCaller() {
        // The constraint name is a schema detail. It is logged, not returned.
        ResponseEntity<ErrorResponse> response = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("violates unique constraint \"uq_features_dedupe_key\""),
                request("/api/dh/weapons/custom"));

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getMessage()).doesNotContain("uq_features_dedupe_key");
        assertThat(response.getBody().getPath()).isEqualTo("/api/dh/weapons/custom");
    }
}
