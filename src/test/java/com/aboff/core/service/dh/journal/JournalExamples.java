package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Makes journals for the unit tests of what is built from a {@link VisibleJournal}.
 */
final class JournalExamples {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 27, 20, 0);
    static final JournalAudience FOR_ALL = new JournalAudience(JournalAudienceKind.ALL, Set.of());
    static final JournalAudience FOR_SAM = new JournalAudience(JournalAudienceKind.SOME, Set.of(7L));

    private JournalExamples() {
        // Utility class — prevent instantiation.
    }

    static VisibleJournal journal(VisiblePage... pages) {
        return new VisibleJournal(List.of(pages), Map.of(), List.of(), List.of(), null, null);
    }

    static VisiblePage page(String id, String title, String summary, LocalDateTime givenAt, VisiblePart... parts) {
        return new VisiblePage(id, JournalPageKind.PERSON, title, summary, null, null, null, false, null, null, FOR_ALL,
                givenAt, null, List.of(parts), List.of(), List.of(), List.of(), Set.of(7L, 8L));
    }

    static VisiblePage session(String id, boolean isRunning, VisibleLine... lines) {
        return session(id, isRunning, List.of(), lines);
    }

    static VisiblePage session(String id, boolean isRunning, List<VisiblePart> parts, VisibleLine... lines) {
        return new VisiblePage(id, JournalPageKind.SESSION, "Session", null, null, 6, null, isRunning, null, null, FOR_ALL,
                NOW, null, parts, List.of(lines), List.of(), List.of(), Set.of(7L, 8L));
    }

    static VisiblePage pageWith(JournalPictureResponse picture) {
        return new VisiblePage("p", JournalPageKind.PLACE, "P", null, picture, null, null, false, null, null, FOR_ALL,
                NOW, null, List.of(), List.of(), List.of(), List.of(), Set.of(7L, 8L));
    }

    static VisiblePage map(String id, String title, VisiblePin... pins) {
        return new VisiblePage(id, JournalPageKind.MAP, title, null, null, null, null, false, null, null, FOR_ALL,
                NOW, null, List.of(), List.of(), List.of(pins), List.of(), Set.of(7L, 8L));
    }

    static VisiblePin pin(String id, String label, JournalAudience audience) {
        return new VisiblePin(id, 0.25, 0.75, label, JournalPinSign.INN, null, audience);
    }

    static VisibleLine line(String id, String text, JournalAudience audience, LocalDateTime givenAt) {
        return new VisibleLine(new VisiblePart(id, null, text, audience, givenAt), givenAt, false, 0);
    }

    static VisiblePart part(String id, String heading, String text, LocalDateTime givenAt) {
        return new VisiblePart(id, heading, text, FOR_ALL, givenAt);
    }
}
