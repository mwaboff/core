package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Searches a {@link VisibleJournal}, and so only what the viewer may see. Every word has to occur, also
 * in the middle of another one; case and accents don't matter.
 */
final class JournalSearch {

    private static final int MIN_LENGTH = 2;
    private static final int MAX_LENGTH = 100;
    private static final int MAX_HITS = 20;

    /** Where the words were found, the best first. */
    private enum Place { TITLE, SUMMARY, HEADING, TEXT, LABEL }

    /**
     * A page that was found.
     *
     * @param page the page
     * @param part the part with the words, null if they don't stand in one
     * @param audience who the part or pin with the words is for, or the page if they stand in neither
     * @param snippet plain text around the first of the words, or null if there is nothing to show but
     *                the title
     * @param place where the words are
     */
    record Hit(VisiblePage page, VisiblePart part, JournalAudience audience, String snippet, Place place) {
    }

    private final List<String> words;

    private JournalSearch(String query) {
        words = List.of(comparable(query).split("\\s+"));
    }

    /**
     * Finds the pages with all the words. Words of the title count for every other place on the page,
     * so that a name and a subject find that person's part about it.
     *
     * @param journal the journal of the viewer
     * @param query the words, 2 to 100 characters
     * @return the best hits, each page once at its best place: titles first, then summaries, headings,
     *         texts and the labels of pins, and among those in the order of the journal
     * @throws InvalidFieldException if the query is too short or too long
     */
    static List<Hit> find(VisibleJournal journal, String query) {
        String trimmed = query.strip();
        if (trimmed.length() < MIN_LENGTH || trimmed.length() > MAX_LENGTH) {
            throw new InvalidFieldException("q", "must be %d to %d characters".formatted(MIN_LENGTH, MAX_LENGTH));
        }
        JournalSearch search = new JournalSearch(trimmed);
        return journal.pages().stream()
                .flatMap(page -> search.findOn(page).stream())
                .sorted(Comparator.comparing(Hit::place))
                .limit(MAX_HITS)
                .toList();
    }

    private Optional<Hit> findOn(VisiblePage page) {
        List<String> notInTitle = missingIn(comparable(page.title()), words);
        String summary = page.summary() == null ? "" : page.summary();
        if (notInTitle.isEmpty()) {
            return Optional.of(new Hit(page, null, page.audience(), summary.isEmpty() ? null : snippet(summary),
                    Place.TITLE));
        }
        if (missingIn(comparable(summary), notInTitle).isEmpty()) {
            return Optional.of(new Hit(page, null, page.audience(), snippet(summary), Place.SUMMARY));
        }
        return Stream.concat(
                        page.texts().stream().flatMap(part -> findIn(page, part, notInTitle)),
                        page.pins().stream().flatMap(pin -> findIn(page, pin, notInTitle)))
                .min(Comparator.comparing(Hit::place));
    }

    private Stream<Hit> findIn(VisiblePage page, VisiblePart part, List<String> notInTitle) {
        String heading = part.heading() == null ? "" : part.heading();
        List<String> notInHeading = missingIn(comparable(heading), notInTitle);
        String text = JournalText.plain(part.text());
        if (!missingIn(comparable(text), notInHeading).isEmpty()) {
            return Stream.empty();
        }
        String whole = heading.isEmpty() || text.isEmpty() ? heading + text : heading + ": " + text;
        return Stream.of(new Hit(page, part, part.audience(), snippet(whole),
                notInHeading.isEmpty() ? Place.HEADING : Place.TEXT));
    }

    private Stream<Hit> findIn(VisiblePage page, VisiblePin pin, List<String> notInTitle) {
        if (pin.label() == null || !missingIn(comparable(pin.label()), notInTitle).isEmpty()) {
            return Stream.empty();
        }
        return Stream.of(new Hit(page, null, pin.audience(), snippet(pin.label()), Place.LABEL));
    }

    private static List<String> missingIn(String text, List<String> wanted) {
        return wanted.stream().filter(word -> !text.contains(word)).toList();
    }

    private String snippet(String text) {
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        String comparable = comparable(composed);
        int first = words.stream()
                .mapToInt(comparable::indexOf)
                .filter(position -> position >= 0)
                .min()
                .orElse(0);
        return JournalText.excerpt(composed, first);
    }

    /**
     * Makes lower case letters without accents, one for each character of the composed text, so that a
     * position in the result is the same position there.
     */
    private static String comparable(String text) {
        char[] characters = Normalizer.normalize(text, Normalizer.Form.NFC).toCharArray();
        for (int i = 0; i < characters.length; i++) {
            characters[i] = Character.toLowerCase(withoutAccent(characters[i]));
        }
        return new String(characters);
    }

    private static char withoutAccent(char character) {
        if (character < 128) {
            return character;
        }
        String parts = Normalizer.normalize(String.valueOf(character), Normalizer.Form.NFD);
        boolean isLetterWithMark = parts.length() > 1 && Character.getType(parts.charAt(1)) == Character.NON_SPACING_MARK;
        return isLetterWithMark ? parts.charAt(0) : character;
    }
}
