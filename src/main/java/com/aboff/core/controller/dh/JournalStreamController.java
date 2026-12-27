package com.aboff.core.controller.dh;

import com.aboff.core.service.dh.journal.JournalStreams;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * REST controller for the live connection to a campaign's journal, for its players and game masters
 * alike.
 */
@RestController
@RequestMapping("/api/dh/campaigns/{campaignId}/journal")
@RequiredArgsConstructor
public class JournalStreamController {

    /** Without {@code no-transform} the proxy would compress the stream. */
    private static final String CACHE_CONTROL = "no-store, no-transform";

    private final JournalStreams journalStreams;

    /**
     * Opens an event stream that tells the current user when their journal changes.
     * <p>
     * The refusal is made here, without a body: the usual one is JSON, which a request for an event
     * stream doesn't accept.
     * </p>
     *
     * @param campaignId The campaign ID
     * @param authentication The authenticated user
     * @return The stream; 204, which tells a browser not to come back by itself, if there is no room for
     *         another one; 404 for anybody without access
     */
    @GetMapping("/stream")
    public ResponseEntity<SseEmitter> openStream(
            @PathVariable Long campaignId,
            Authentication authentication) {

        try {
            return journalStreams.open(campaignId, authentication)
                    .map(stream -> ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL).body(stream))
                    .orElseGet(() -> ResponseEntity.noContent().build());
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /**
     * Ends a stream whose reader has gone, which happens all the time and is no error.
     *
     * @param exception What the server found out while sending
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void endStream(AsyncRequestNotUsableException exception) {
        // Nobody is there to answer to.
    }
}
