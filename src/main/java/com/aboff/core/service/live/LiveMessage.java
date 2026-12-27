package com.aboff.core.service.live;

import java.time.Duration;

/**
 * Something that is too quick to be loaded with an ordinary request, so its contents are passed on
 * themselves. Made with {@link #latest} or {@link #moment}.
 *
 * @param type what the browser knows it by
 * @param about what it is the latest about, null for a moment
 * @param step tells which one is the latest, 0 for a moment
 * @param keepFor when a moment is over, null for a latest
 * @param data the contents, sent as JSON
 */
public record LiveMessage(String type, String about, int step, Duration keepFor, Object data) {

    /**
     * Makes a message of which only the newest counts, such as a text while it is typed. It takes the
     * place of one that still waits. One that was overtaken by a later step is dropped. If messages about
     * more than 16 different things wait for a reader, they lose the topic.
     *
     * @param type what the browser knows it by
     * @param about the ID of what it is about, within the type
     * @param step a number that never goes down
     * @param data the contents
     * @return the message
     */
    public static LiveMessage latest(String type, String about, int step, Object data) {
        return new LiveMessage(type, about, step, null, data);
    }

    /**
     * Makes a message that is worth nothing later, such as pointing at something. At most the newest few
     * wait for a reader.
     *
     * @param type what the browser knows it by
     * @param data the contents
     * @param keepFor after how long it isn't sent any more
     * @return the message
     */
    public static LiveMessage moment(String type, Object data, Duration keepFor) {
        return new LiveMessage(type, null, 0, keepFor, data);
    }

    boolean isMoment() {
        return about == null;
    }
}
