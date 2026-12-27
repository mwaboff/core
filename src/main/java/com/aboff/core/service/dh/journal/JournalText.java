package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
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
    private static final Pattern ESCAPED = Pattern.compile("\\\\.");
    private static final Pattern OPEN_SINGLE_QUOTE = Pattern.compile("(?:^|\\s)'[^']*+$");
    private static final Pattern STARTS_WITH_TITLE = Pattern.compile("[\\s>*+-]*+[\"'(]");

    private JournalText() {
        // Utility class — prevent instantiation.
    }

    /**
     * Takes out every reference to something the reader may not see, or that doesn't exist.
     * <ol>
     *   <li>The words of an ordinary link stay as plain words; its address and title go. A picture
     *       goes altogether.</li>
     *   <li>Markdown knows many other ways to write a reference, each with places for words that
     *       aren't shown. A line that still has one goes as a whole. So does its paragraph if the
     *       line doesn't seem to be all of it.</li>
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
            result.append(withoutHiddenLines(paragraph, visiblePageIds));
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

    /** Drops each line with a hidden reference, or the paragraph if that isn't enough. */
    private static String withoutHiddenLines(String paragraph, Set<String> visiblePageIds) {
        if (!hasHiddenReference(paragraph, visiblePageIds)) {
            return paragraph;
        }
        String end = paragraph.endsWith("\n") ? "\n" : "";
        List<String> lines = paragraph.lines().toList();
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (!hasHiddenReference(lines.get(i), visiblePageIds)) {
                kept.add(lines.get(i));
            } else if (!standsAlone(lines, i)) {
                return end;
            }
        }
        // A reference that is itself spread over two lines is in none of them.
        String rest = String.join("\n", kept);
        return hasHiddenReference(rest, visiblePageIds) ? end : rest + end;
    }

    /**
     * Says whether a line with a reference holds all that belongs to it: every bracket and quote is
     * closed, no name of a definition stands before it and no title after it.
     */
    private static boolean standsAlone(List<String> lines, int index) {
        String line = ESCAPED.matcher(lines.get(index).replaceFirst("^[\\s>]*+", "")).replaceAll("");
        boolean isClosed = count(line, '(') == count(line, ')')
                && count(line, '[') == count(line, ']')
                && count(line, '<') == count(line, '>')
                && count(line, '"') % 2 == 0
                && !OPEN_SINGLE_QUOTE.matcher(line).find();
        boolean followsName = index > 0 && lines.get(index - 1).stripTrailing().endsWith(":");
        boolean precedesTitle = index + 1 < lines.size()
                && STARTS_WITH_TITLE.matcher(lines.get(index + 1)).lookingAt();
        return isClosed && !followsName && !precedesTitle;
    }

    private static long count(String line, char wanted) {
        return line.chars().filter(character -> character == wanted).count();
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
