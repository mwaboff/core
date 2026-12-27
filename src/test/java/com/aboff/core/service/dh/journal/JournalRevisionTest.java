package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static com.aboff.core.service.dh.journal.JournalExamples.FOR_ALL;
import static com.aboff.core.service.dh.journal.JournalExamples.FOR_SAM;
import static com.aboff.core.service.dh.journal.JournalExamples.NOW;
import static com.aboff.core.service.dh.journal.JournalExamples.journal;
import static com.aboff.core.service.dh.journal.JournalExamples.page;
import static com.aboff.core.service.dh.journal.JournalExamples.part;
import static org.assertj.core.api.Assertions.assertThat;

class JournalRevisionTest {

    private static final VisiblePart PART = part("a", "Debt", "text", NOW);
    private static final VisiblePart OTHER_PART = part("b", null, "more", NOW);

    @Test
    void isShortAndFitsIntoAnAddress() {
        assertThat(JournalRevision.of("Alpha", journal())).matches("[\\w-]{22}");
        assertThat(JournalRevision.of(page("p", "P", null, NOW))).matches("[\\w-]{22}");
    }

    @Test
    void theSameThingsHaveTheSameRevision() {
        assertThat(JournalRevision.of("Alpha", journal(page("p", "P", "S", NOW, PART))))
                .isEqualTo(JournalRevision.of("Alpha", journal(page("p", "P", "S", NOW, PART))));
        assertThat(JournalRevision.of(page("p", "P", "S", NOW, PART)))
                .isEqualTo(JournalRevision.of(page("p", "P", "S", NOW, PART)));
    }

    @Test
    void everythingOnAPageCounts() {
        List<VisiblePage> pages = List.of(
                page("p", "P", null, NOW),
                page("q", "P", null, NOW),
                page("p", "Q", null, NOW),
                page("p", "P", "", NOW),
                page("p", "P", "null", NOW),
                pageWith(JournalPageKind.PLACE, null, null, FOR_ALL),
                pageWith(JournalPageKind.SESSION, null, null, FOR_ALL),
                pageWith(JournalPageKind.SESSION, 1, null, FOR_ALL),
                pageWith(JournalPageKind.SESSION, null, LocalDate.of(2026, 12, 20), FOR_ALL),
                pageWith(JournalPageKind.PLACE, null, null, FOR_SAM),
                pageWith(JournalPageKind.PLACE, null, null,
                        new JournalAudience(JournalAudienceKind.SOME, Set.of(7L, 8L))),
                page("p", "P", null, NOW, PART),
                page("p", "P", null, NOW, PART, OTHER_PART),
                page("p", "P", null, NOW, OTHER_PART, PART),
                page("p", "P", null, NOW, part("a", "Debt", "text!", NOW)),
                page("p", "P", null, NOW, part("a", "Deb", "ttext", NOW)),
                page("p", "P", null, NOW, new VisiblePart("a", "Debt", "text", FOR_SAM, NOW)));

        assertThat(pages.stream().map(JournalRevision::of)).doesNotHaveDuplicates();
        assertThat(pages.stream().map(page -> JournalRevision.of("Alpha", journal(page)))).doesNotHaveDuplicates();
    }

    @Test
    void everythingElseInTheJournalCounts() {
        JournalCharacterResponse maren = new JournalCharacterResponse(1L, "Maren", "Elf", null, null, 3, null);

        assertThat(Stream.of(
                JournalRevision.of("Alpha", journal()),
                JournalRevision.of("Beta", journal()),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), List.of(maren))),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), List.of(maren.withPageId("p"))))))
                .doesNotHaveDuplicates();
    }

    @Test
    void timesDoNotCount() {
        assertThat(JournalRevision.of(page("p", "P", null, NOW, part("a", null, "text", NOW))))
                .isEqualTo(JournalRevision.of(
                        page("p", "P", null, NOW.plusDays(1), part("a", null, "text", NOW.plusDays(2)))));
    }

    private static VisiblePage pageWith(JournalPageKind kind, Integer number, LocalDate date, JournalAudience audience) {
        return new VisiblePage("p", kind, "P", null, number, date, null, audience, NOW, List.of());
    }
}
