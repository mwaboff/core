package com.aboff.core.service.live;

import java.util.Map;

/**
 * What one reader may know of a topic at one moment.
 */
public interface LiveView {

    /**
     * Returns everything the reader may know, and nothing else. They are told of a change only if this is
     * different from last time. It is compared with {@code equals} and never sent.
     * <p>
     * Whatever is in here has to call {@link LiveConnections#look} when it changes. Otherwise the next
     * change that is hidden from this reader would be the one that tells them.
     * </p>
     *
     * @return a value whose {@code equals} compares its contents, so no entities; never null
     */
    Object known();

    /**
     * Returns what to send along when something has changed.
     *
     * @return the data of {@code changed}, sent as JSON
     */
    default Object message() {
        return Map.of();
    }

    /**
     * Decides whether the reader may get a message that was {@link LiveConnections#pass passed on}. It is
     * asked right before sending, of the view from the last look. So whatever this decides by has to call
     * {@link LiveConnections#look} when it changes, also if it isn't in {@link #known}.
     *
     * @param data the contents of the message
     * @return true if they may
     */
    default boolean allows(Object data) {
        return false;
    }
}
