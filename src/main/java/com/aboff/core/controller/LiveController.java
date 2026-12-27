package com.aboff.core.controller;

import com.aboff.core.service.live.LiveConnections;
import com.aboff.core.service.live.LiveTopic;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Set;

import static java.util.stream.Collectors.toSet;

/**
 * REST controller for the one live connection a page has, whatever it shows.
 */
@RestController
@RequestMapping("/api/live")
@RequiredArgsConstructor
public class LiveController {

    /** Each topic is looked at after each of its changes, for every connection. */
    private static final int MOST_TOPICS = 10;

    /** Without {@code no-transform} the proxy would compress the stream. */
    private static final String CACHE_CONTROL = "no-store, no-transform";

    private final LiveConnections liveConnections;

    /**
     * Opens an event stream that tells the current user when something they listen to changes. A topic
     * they have no access to is no error here: the stream says so.
     * <p>
     * A refusal has no body: the usual one is JSON, which a request for an event stream doesn't accept.
     * </p>
     *
     * @param on What to listen to, 1 to 10 topics such as {@code journal:12}
     * @param authentication The authenticated user
     * @return The stream; 204, which tells a browser not to come back by itself, if there is no room for
     *         another one; 400 for anything but 1 to 10 topics
     */
    @GetMapping
    public ResponseEntity<SseEmitter> open(
            @RequestParam(defaultValue = "") List<String> on,
            Authentication authentication) {

        Set<LiveTopic> topics;
        try {
            topics = on.stream().map(LiveTopic::parse).collect(toSet());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        if (topics.isEmpty() || topics.size() > MOST_TOPICS) {
            return ResponseEntity.badRequest().build();
        }
        return liveConnections.open(topics, authentication)
                .map(stream -> ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, CACHE_CONTROL).body(stream))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
