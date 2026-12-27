package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the references in the journal's Markdown: {@code [words](page:ID)} links to another page,
 * {@code ![words](picture:ID)} shows a picture.
 */
final class JournalText {

    /** The start of a reference, with every way to write its colon. */
    private static final String REFERENCE = "(page|picture)\\\\?(?::|%3A|&#0*58;|&#x0*3A;|&colon;)";

    /**
     * What comes after the brackets with the words: {@code (page:ID} in a link, {@code : page:ID} in
     * the definition of a reference link.
     */
    private static final Pattern ADDRESS = Pattern.compile(
            "([(:])\\s*+<?\\s*+" + REFERENCE + "([\\w-]*+)[^\\s()<>]*+>?", Pattern.CASE_INSENSITIVE);

    /** A reference anywhere in a text. Only with a whole ID, so that "page:12" can be written. */
    private static final Pattern ANYWHERE = Pattern.compile(
            "<?" + REFERENCE + "([" + RandomIdGenerator.ALPHABET + "]{" + RandomIdGenerator.LENGTH + ",}+)"
                    + "(?:[?#/][^\\s()<>]*+)?+>?", Pattern.CASE_INSENSITIVE);

    private JournalText() {
        // Utility class — prevent instantiation.
    }

    /**
     * Takes out every reference to something the reader may not see, or that doesn't exist. The words
     * of a link stay as plain words; its address and title go. A picture goes altogether, and so does
     * the definition of a reference link. All else stays as typed.
     *
     * @param text Markdown, or null
     * @param visiblePageIds the pages the reader may see
     * @return the text for this reader, or null if there was none
     */
    static String forReader(String text, Set<String> visiblePageIds) {
        if (text == null) {
            return null;
        }
        return ANYWHERE.matcher(withoutHiddenLinks(text, visiblePageIds)).replaceAll(match ->
                isVisible(match, 1, visiblePageIds) ? Matcher.quoteReplacement(match.group()) : "");
    }

    /**
     * Says whether a text refers to a page.
     *
     * @param text Markdown
     * @param pageId the ID of the page
     * @return true if it does, in whichever way it is written
     */
    static boolean mentions(String text, String pageId) {
        return ANYWHERE.matcher(text).results().anyMatch(match -> isVisible(match, 1, Set.of(pageId)));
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
                if (address.lookingAt() && !isVisible(address, 2, visiblePageIds)) {
                    int end = endOfLink(text, address);
                    if (end != -1) {
                        keepWordsOnly(result, start, address);
                        position = end;
                        continue;
                    }
                }
            }
            result.append(character);
            position++;
        }
        return result.toString();
    }

    /** Leaves the words of a link. Nothing is left of a picture or a definition. */
    private static void keepWordsOnly(StringBuilder result, int start, MatchResult address) {
        boolean isPicture = start > 0 && result.charAt(start - 1) == '!'
                && address.group(2).equalsIgnoreCase("picture");
        if (isDefinition(address)) {
            result.setLength(start);
        } else if (isPicture) {
            result.setLength(start - 1);
        } else {
            result.deleteCharAt(start);
        }
    }

    private static boolean isDefinition(MatchResult address) {
        return address.group(1).equals(":");
    }

    /**
     * Finds the end of a link or definition, title included.
     *
     * @return the position after it, or -1 if the brackets of a link are never closed
     */
    private static int endOfLink(String text, MatchResult address) {
        int paragraphEnd = text.indexOf("\n\n", address.end());
        int limit = paragraphEnd == -1 ? text.length() : paragraphEnd;
        int titleEnd = endOfTitle(text, address.end(), limit);
        if (isDefinition(address)) {
            return titleEnd;
        }
        int closingBracket = text.indexOf(')', titleEnd);
        return closingBracket == -1 || closingBracket >= limit ? -1 : closingBracket + 1;
    }

    /**
     * Skips the title behind an address: "…", '…' or (…).
     *
     * @return the position after it, or the start if there is none
     */
    private static int endOfTitle(String text, int start, int limit) {
        int position = start;
        while (position < limit && Character.isWhitespace(text.charAt(position))) {
            position++;
        }
        if (position == start || position == limit) {
            return start;
        }
        char opening = text.charAt(position);
        if (opening != '"' && opening != '\'' && opening != '(') {
            return start;
        }
        char closing = opening == '(' ? ')' : opening;
        for (position++; position < limit; position++) {
            char character = text.charAt(position);
            if (character == '\\') {
                position++;
            } else if (character == closing) {
                return position + 1;
            }
        }
        return start;
    }

    /** Campaigns have no pictures yet, so none is visible. */
    private static boolean isVisible(MatchResult reference, int kindGroup, Set<String> visiblePageIds) {
        return reference.group(kindGroup).equalsIgnoreCase("page")
                && visiblePageIds.contains(reference.group(kindGroup + 1));
    }
}
