package com.aboff.core.service.dh.journal;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Lets nobody ping more often than others can follow. It remembers one second and nothing else.
 */
@Component
class JournalPingLimit {

    private static final int MOST_IN_A_SECOND = 4;
    private static final long SECOND = Duration.ofSeconds(1).toNanos();

    private final Map<Long, Deque<Long>> pingsByUser = new HashMap<>();

    /**
     * Counts a ping, unless it is one too many.
     *
     * @param userId who pings
     * @param now the time, from {@link System#nanoTime}
     * @return whether the ping may go out
     */
    synchronized boolean allows(Long userId, long now) {
        pingsByUser.values().removeIf(pings -> {
            pings.removeIf(time -> now - time >= SECOND);
            return pings.isEmpty();
        });
        Deque<Long> pings = pingsByUser.computeIfAbsent(userId, _ -> new ArrayDeque<>());
        return pings.size() < MOST_IN_A_SECOND && pings.add(now);
    }
}
