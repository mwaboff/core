package com.aboff.core.util;

import java.util.regex.Pattern;

/**
 * Prepares text typed by a user for storage.
 * <p>
 * The text is kept as typed, including {@code <} and {@code &}. It is not made safe for HTML:
 * whoever shows it must escape it, or clean it if it is ever shown as formatted text.
 * </p>
 */
public final class PlainTextUtil {

    /** Control characters except tab and line feed, and halves of a cut character such as an emoji. */
    private static final Pattern NOT_TEXT = Pattern.compile("[\\p{Cntrl}\\p{Cs}&&[^\\t\\n]]");

    private PlainTextUtil() {
        // Utility class — prevent instantiation.
    }

    /**
     * Turns every line ending into a line feed and removes what is not text. The result is never
     * longer than the input, and tidying it again changes nothing.
     *
     * @param text the text as sent by the client, may be null
     * @return the tidied text, or null if there was none
     */
    public static String tidy(String text) {
        if (text == null) {
            return null;
        }
        String unixLines = text.replace("\r\n", "\n").replace('\r', '\n');
        return NOT_TEXT.matcher(unixLines).replaceAll("");
    }

    /**
     * Tidies the text of a field with one line, such as a title, and takes the spaces around it away.
     *
     * @param text the text as sent by the client, may be null
     * @return the tidied text, or null if nothing is left
     */
    public static String tidyLine(String text) {
        String tidied = text == null ? "" : tidy(text).strip();
        return tidied.isEmpty() ? null : tidied;
    }
}
