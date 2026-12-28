package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.util.stream.Collectors.toCollection;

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

    /** A link whose address isn't closed yet at the end of its line. */
    private static final Pattern UNFINISHED_ADDRESS = Pattern.compile("(?m)!?\\[([^\\[\\]\\n]*+)\\]\\([^()\\n]*+$");

    private static final Pattern ENTITY = Pattern.compile("&(?:#x([0-9a-f]++);?|#([0-9]++);?|([a-z][a-z0-9]*+);)");
    private static final Pattern PERCENT_CODE = Pattern.compile("%([0-9a-f]{2})");
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Cntrl}&&[^\\t\\n]]");

    private static final Pattern BLANK_LINES = Pattern.compile("(?<=\\n)(?=[ \\t]*+\\n)");

    /** A definition for reference links, or a line that only draws a rule, a table or a box of code. */
    private static final Pattern LINES_WITHOUT_WORDS = Pattern.compile(
            "(?m)^[ \\t>]*+(?:\\[[^\\]\\n]++\\]:.*+|[-*_=|: \\t]++|(?:`{3}|~{3}).*+)$");

    private static final Pattern LINE_START = Pattern.compile(
            "(?m)^[ \\t>]*+(?:#{1,6}[ \\t]++|[-*+][ \\t]++(?:\\[[ xX]\\][ \\t]++)?)?");

    /** A link or picture with any address, once the journal's own are gone. */
    private static final Pattern LINK = Pattern.compile("!?\\[([^\\[\\]\\n]*+)\\]\\([^()\\n]*+(?:\\([^()\\n]*+\\)[^()\\n]*+){0,5}+\\)");

    /**
     * An escaped sign, or signs for bold, italic, struck out, code and columns. A row of underscores
     * is tried from its start only, or a long one would take many seconds.
     */
    private static final Pattern SIGNS = Pattern.compile("""
            \\\\(\\p{Punct})|(?<=\\S)\\*++|\\*++(?=\\S)|~~|`++|\\|\
            |(?<![\\p{L}\\p{N}_])_++(?=\\S)|(?<=[^\\s_])_++(?![\\p{L}\\p{N}_])""");

    private static final Pattern SPACES = Pattern.compile("\\s++");

    private static final int EXCERPT_LENGTH = 120;
    private static final int EXCERPT_LEAD = 40;

    /**
     * What a reader may be referred to.
     *
     * @param pageIds the pages
     * @param pictureIds the pictures
     */
    record Targets(Set<String> pageIds, Set<String> pictureIds) {

        static final Targets NONE = new Targets(Set.of(), Set.of());

        private boolean contain(String kind, String id) {
            return (kind.equalsIgnoreCase("page") ? pageIds : pictureIds).contains(id);
        }
    }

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
     * @param visible what the reader may see
     * @return the text for this reader, or null if there was none
     */
    static String forReader(String text, Targets visible) {
        if (text == null) {
            return null;
        }
        String withoutLinks = withoutHiddenLinks(text, visible);
        if (!hasHiddenReference(withoutLinks, visible)) {
            return withoutLinks;
        }
        StringBuilder result = new StringBuilder(withoutLinks.length());
        for (String paragraph : BLANK_LINES.split(withoutLinks)) {
            if (!hasHiddenReference(paragraph, visible)) {
                result.append(paragraph);
            } else if (paragraph.endsWith("\n")) {
                result.append('\n');
            }
        }
        return result.toString();
    }

    /**
     * Leaves the words of a text and none of its references, whoever may see them. While a text is
     * written, an address can end in the middle; it goes as well.
     *
     * @param text Markdown
     * @return the text as a reader sees it who may see no page and no picture
     */
    static String withoutLinks(String text) {
        return forReader(UNFINISHED_ADDRESS.matcher(text).replaceAll("$1"), Targets.NONE);
    }

    /**
     * Makes plain text on one line: the words a reader sees, without the signs of Markdown and without
     * addresses. Rare spellings may keep a sign.
     *
     * @param text Markdown
     * @return the words
     */
    static String plain(String text) {
        String words = LINES_WITHOUT_WORDS.matcher(withoutHiddenLinks(text, Targets.NONE)).replaceAll("");
        words = LINE_START.matcher(words).replaceAll("");
        words = LINK.matcher(words).replaceAll("$1");
        words = SIGNS.matcher(words).replaceAll(sign -> sign.group(1) != null
                ? Matcher.quoteReplacement(sign.group(1))
                : sign.group().equals("|") ? " " : "");
        return SPACES.matcher(words).replaceAll(" ").strip();
    }

    /**
     * Cuts about 120 characters out of a plain text, between words where possible, with "…" where
     * something is missing.
     *
     * @param plain the text
     * @param position what has to be in the excerpt, counted in characters
     * @return the excerpt
     */
    static String excerpt(String plain, int position) {
        int start = Math.max(0, position - EXCERPT_LEAD);
        if (start > 0) {
            int space = plain.indexOf(' ', start);
            start = space >= 0 && space < position ? space + 1 : start;
        }
        int end = Math.min(plain.length(), start + EXCERPT_LENGTH);
        if (end < plain.length()) {
            int space = plain.lastIndexOf(' ', end);
            end = space > position ? space : end;
        }
        // Never one half of a character such as an emoji.
        start -= start > 0 && Character.isLowSurrogate(plain.charAt(start)) ? 1 : 0;
        end -= end < plain.length() && Character.isLowSurrogate(plain.charAt(end)) ? 1 : 0;
        return (start > 0 ? "…" : "") + plain.substring(start, end) + (end < plain.length() ? "…" : "");
    }

    /**
     * Says whether a text refers to a page.
     *
     * @param text Markdown
     * @param pageId the ID of the page
     * @return true if it does, in whichever way it is written
     */
    static boolean mentions(String text, String pageId) {
        Targets page = new Targets(Set.of(pageId), Set.of());
        return REFERENCE.matcher(decoded(text)).results().anyMatch(match -> page.contain(match.group(1), match.group(3)));
    }

    /**
     * Finds the pictures a text shows.
     *
     * @param text Markdown
     * @return whatever stands where the ID of a picture belongs, in whichever way it is written, each
     *         once and in the order of the text
     */
    static Set<String> pictures(String text) {
        return REFERENCE.matcher(decoded(text)).results()
                .filter(match -> match.group(1).equals("picture"))
                .map(match -> match.group(3))
                .collect(toCollection(LinkedHashSet::new));
    }

    /**
     * Reads the text once from start to end. It remembers where square brackets were opened, so that
     * a link or picture may stand inside the words of another link.
     */
    private static String withoutHiddenLinks(String text, Targets visible) {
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
                if (address.lookingAt() && !visible.contain(address.group(1), address.group(2))) {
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

    private static boolean hasHiddenReference(String text, Targets visible) {
        return REFERENCE.matcher(decoded(text)).results()
                .filter(JournalText::isReference)
                .anyMatch(match -> !visible.contain(match.group(1), match.group(3)));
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
        boolean hasCodes = copy.indexOf('&') >= 0 || copy.indexOf('%') >= 0;
        for (int depth = 0; hasCodes && depth < 3; depth++) {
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
}
