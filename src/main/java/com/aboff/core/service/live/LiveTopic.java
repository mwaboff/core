package com.aboff.core.service.live;

import java.util.regex.Pattern;

/**
 * Something a page can listen to: a feature, and the ID of what it is about there. Written
 * {@code name:12}.
 *
 * @param feature the {@link LiveFeature#name() name} of the feature
 * @param id the ID, whose meaning only the feature knows
 */
public record LiveTopic(String feature, Long id) {

    private static final Pattern WRITTEN = Pattern.compile("[A-Za-z][A-Za-z0-9-]*:[1-9]\\d{0,17}");

    /**
     * Reads a topic. Whether there is such a feature or ID isn't checked here.
     *
     * @param text the topic as {@link #toString} writes it
     * @return the topic
     * @throws IllegalArgumentException if it is written in any other way
     */
    public static LiveTopic parse(String text) {
        if (!WRITTEN.matcher(text).matches()) {
            throw new IllegalArgumentException("Not a topic");
        }
        String[] parts = text.split(":");
        return new LiveTopic(parts[0], Long.valueOf(parts[1]));
    }

    @Override
    public String toString() {
        return feature + ":" + id;
    }
}
