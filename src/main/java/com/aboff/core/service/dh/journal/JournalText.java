package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the references in the journal's Markdown: {@code [words](page:ID)} links to another page,
 * {@code ![words](picture:ID)} shows a picture.
 */
final class JournalText {

    /** What follows the words of a link as the editor writes it: {@code (page:ID)} or {@code (page:ID "title")}. */
    private static final Pattern ADDRESS = Pattern.compile("""
            \\([ \\t]*+(page|picture):([\\w-]*+)[ \\t]*+\
            (?:"[^"\\\\\\n]*+"|'[^'\\\\\\n]*+'|\\([^()\\\\\\n]*+\\))?+[ \\t]*+\\)""", Pattern.CASE_INSENSITIVE);

    /** A reference in a {@link #decoded} text, whatever stands around it. */
    private static final Pattern REFERENCE = Pattern.compile(
            "(page|picture)\\s*+:(\\s*+)([" + RandomIdGenerator.ALPHABET + "]{" + RandomIdGenerator.LENGTH + ",}+)");

    private static final Pattern ENTITY = Pattern.compile("&(?:#x([0-9a-f]++);?|#([0-9]++);?|([a-z][a-z0-9]*+);)");
    private static final Pattern PERCENT_CODE = Pattern.compile("%([0-9a-f]{2})");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Cntrl}&&[^\\t\\n]]");

    private static final Pattern BLANK_LINES = Pattern.compile("(?<=\\n)(?=[ \\t]*+\\n)");

    private JournalText() {
        // Utility class — prevent instantiation.
    }

    /**
     * Takes out every reference to something the reader may not see, or that doesn't exist.
     * <ol>
     *   <li>The words of an ordinary link stay as plain words; its address and title go. A picture
     *       goes altogether.</li>
     *   <li>Markdown knows many other ways to write a reference, each with places for words that
     *       aren't shown. A paragraph that still has one goes as a whole.</li>
     * </ol>
     *
     * @param text Markdown, or null
     * @param visiblePageIds the pages the reader may see
     * @return the text for this reader, or null if there was none
     */
    static String forReader(String text, Set<String> visiblePageIds) {
        if (text == null) {
            return null;
        }
        String withoutLinks = withoutHiddenLinks(text, visiblePageIds);
        if (!hasHiddenReference(withoutLinks, visiblePageIds)) {
            return withoutLinks;
        }
        StringBuilder result = new StringBuilder(withoutLinks.length());
        for (String paragraph : BLANK_LINES.split(withoutLinks)) {
            if (!hasHiddenReference(paragraph, visiblePageIds)) {
                result.append(paragraph);
            } else if (paragraph.endsWith("\n")) {
                result.append('\n');
            }
        }
        return result.toString();
    }

    /**
     * Says whether a text refers to a page.
     *
     * @param text Markdown
     * @param pageId the ID of the page
     * @return true if it does, in whichever way it is written
     */
    static boolean mentions(String text, String pageId) {
        return REFERENCE.matcher(decoded(text)).results().anyMatch(match -> isVisible(match, 1, 3, Set.of(pageId)));
    }

    /**
     * Reads the text once from start to end. It remembers where square brackets were opened, so that
     * a link or picture may stand inside the words of another link.
     */
    private static String withoutHiddenLinks(String text, Set<String> visiblePageIds) {
        Matcher address = ADDRESS.matcher(text);
        StringBuilder result = new StringBuilder(text.length());
        Deque<Integer> openBrackets = new ArrayDeque<>();
        int position = 0;
        while (position < text.length()) {
            char character = text.charAt(position);
            if (character == '\\' && position + 1 < text.length()) {
                result.append(text, position, position + 2);
                position += 2;
                continue;
            }
            if (character == '[') {
                openBrackets.push(result.length());
            }
            if (character == ']' && !openBrackets.isEmpty()) {
                int start = openBrackets.pop();
                address.region(position + 1, text.length());
                if (address.lookingAt() && !isVisible(address, 1, 2, visiblePageIds)) {
                    keepWordsOnly(result, start, address);
                    position = address.end();
                    continue;
                }
            }
            result.append(character);
            position++;
        }
        return result.toString();
    }

    /** Leaves the words of a link, and nothing of a picture. */
    private static void keepWordsOnly(StringBuilder result, int start, MatchResult address) {
        if (start > 0 && result.charAt(start - 1) == '!' && address.group(1).equalsIgnoreCase("picture")) {
            result.setLength(start - 1);
        } else {
            result.deleteCharAt(start);
        }
    }

    private static boolean hasHiddenReference(String text, Set<String> visiblePageIds) {
        return REFERENCE.matcher(decoded(text)).results()
                .filter(JournalText::isReference)
                .anyMatch(match -> !isVisible(match, 1, 3, visiblePageIds));
    }

    /**
     * Tells a reference from a sentence such as "Front page: investigating the murder". After a space
     * only something with a digit is taken for an ID.
     */
    private static boolean isReference(MatchResult match) {
        return match.group(2).isEmpty() || match.group(3).chars().anyMatch(Character::isDigit);
    }

    /**
     * Makes a copy for comparing: lower case, without backslashes and invisible characters, and with
     * the character behind each entity and percent code. Codes may stand inside codes.
     */
    private static String decoded(String text) {
        String copy = text.toLowerCase(Locale.ROOT);
        for (int depth = 0; depth < 3; depth++) {
            copy = ENTITY.matcher(copy).replaceAll(JournalText::entityValue);
            copy = PERCENT_CODE.matcher(copy).replaceAll(match -> character(match.group(1), 16));
        }
        return INVISIBLE.matcher(copy.replace("\\", "")).replaceAll("");
    }

    private static String entityValue(MatchResult entity) {
        if (entity.group(1) != null) {
            return character(entity.group(1), 16);
        }
        if (entity.group(2) != null) {
            return character(entity.group(2), 10);
        }
        return switch (entity.group(3)) {
            case "colon" -> ":";
            case "amp" -> "&";
            case "percnt" -> "%";
            default -> "";
        };
    }

    /** Only letters, digits and signs matter in a reference; every other character becomes nothing. */
    private static String character(String code, int radix) {
        String digits = code.replaceFirst("^0++", "");
        if (digits.isEmpty() || digits.length() > 3) {
            return "";
        }
        int value = Integer.parseInt(digits, radix);
        return value > ' ' && value < 127
                ? Matcher.quoteReplacement(String.valueOf((char) value).toLowerCase(Locale.ROOT))
                : "";
    }

    /** Campaigns have no pictures yet, so none is visible. */
    private static boolean isVisible(MatchResult reference, int kindGroup, int idGroup, Set<String> visiblePageIds) {
        return reference.group(kindGroup).equalsIgnoreCase("page")
                && visiblePageIds.contains(reference.group(idGroup));
    }
}
