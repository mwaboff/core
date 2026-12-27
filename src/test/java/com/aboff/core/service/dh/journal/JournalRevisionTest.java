package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static com.aboff.core.service.dh.journal.JournalExamples.FOR_ALL;
import static com.aboff.core.service.dh.journal.JournalExamples.FOR_SAM;
import static com.aboff.core.service.dh.journal.JournalExamples.NOW;
import static com.aboff.core.service.dh.journal.JournalExamples.journal;
import static com.aboff.core.service.dh.journal.JournalExamples.line;
import static com.aboff.core.service.dh.journal.JournalExamples.map;
import static com.aboff.core.service.dh.journal.JournalExamples.page;
import static com.aboff.core.service.dh.journal.JournalExamples.part;
import static com.aboff.core.service.dh.journal.JournalExamples.session;
import static org.assertj.core.api.Assertions.assertThat;

class JournalRevisionTest {

    private static final VisiblePart PART = part("a", "Debt", "text", NOW);
    private static final VisiblePart OTHER_PART = part("b", null, "more", NOW);

    private static final JournalNpcResponse NPC = new JournalNpcResponse(44L, "Silas");
    private static final JournalNpcResponse OTHER_NPC = new JournalNpcResponse(44L, "Pell");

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
                pageOf(NPC, 0),
                pageOf(OTHER_NPC, 0),
                JournalExamples.pageWith(new JournalPictureResponse("a", "Map", 800, 600)),
                JournalExamples.pageWith(new JournalPictureResponse("b", "Map", 800, 600)),
                JournalExamples.pageWith(new JournalPictureResponse("a", "Map!", 800, 600)),
                page("p", "P", null, NOW, PART),
                page("p", "P", null, NOW, PART, OTHER_PART),
                page("p", "P", null, NOW, OTHER_PART, PART),
                page("p", "P", null, NOW, part("a", "Debt", "text!", NOW)),
                page("p", "P", null, NOW, part("a", "Deb", "ttext", NOW)),
                page("p", "P", null, NOW, part("a", "Debts", "text", NOW)),
                page("p", "P", null, NOW, new VisiblePart("a", "Debt", "text", FOR_SAM, NOW)),
                session("s", false),
                session("s", true),
                session("s", true, line("a", "text", FOR_ALL, NOW)),
                session("s", true, line("b", "text", FOR_ALL, NOW)),
                session("s", true, line("a", "text!", FOR_ALL, NOW)),
                session("s", true, line("a", "text", FOR_SAM, NOW)),
                map("m", "M"),
                map("m", "M", new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, null, FOR_ALL)),
                map("m", "M", new VisiblePin("b", 0.1, 0.2, "Inn", JournalPinSign.INN, null, FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.2, 0.2, "Inn", JournalPinSign.INN, null, FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.1, 0.1, "Inn", JournalPinSign.INN, null, FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.1, 0.2, null, JournalPinSign.INN, null, FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.BELL, null, FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, "p", FOR_ALL)),
                map("m", "M", new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, null, FOR_SAM)));

        assertThat(pages.stream().map(JournalRevision::of)).doesNotHaveDuplicates();
        assertThat(pages.stream().map(page -> JournalRevision.of("Alpha", journal(page)))).doesNotHaveDuplicates();
    }

    @Test
    void everythingElseInTheJournalCounts() {
        JournalCharacterResponse maren = new JournalCharacterResponse(1L, "Maren", "Elf", null, null, 3, null);

        assertThat(Stream.of(
                JournalRevision.of("Alpha", journal()),
                JournalRevision.of("Beta", journal()),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), Map.of(), List.of(maren), List.of(), null, null)),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), Map.of(), List.of(maren.withPageId("p")), List.of(), null, null)),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), Map.of(), List.of(), List.of(NPC), null, null)),
                JournalRevision.of("Alpha", new VisibleJournal(List.of(), Map.of(), List.of(), List.of(OTHER_NPC), null, null)),
                JournalRevision.of("Alpha", with(new VisibleTable("p", NOW), null)),
                JournalRevision.of("Alpha", with(new VisibleTable("q", NOW), null)),
                JournalRevision.of("Alpha", with(new VisibleTable("p", NOW.plusSeconds(1)), null)),
                JournalRevision.of("Alpha", with(null, new VisibleFear(7, false))),
                JournalRevision.of("Alpha", with(null, new VisibleFear(7, true))),
                JournalRevision.of("Alpha", with(null, new VisibleFear(8, true)))))
                .doesNotHaveDuplicates();
    }

    @Test
    void theVersionDoesNotCount() {
        assertThat(JournalRevision.of(pageOf(NPC, 0))).isEqualTo(JournalRevision.of(pageOf(NPC, 1)));
    }

    @Test
    void timesDoNotCount() {
        assertThat(JournalRevision.of(page("p", "P", null, NOW, part("a", null, "text", NOW))))
                .isEqualTo(JournalRevision.of(
                        page("p", "P", null, NOW.plusDays(1), part("a", null, "text", NOW.plusDays(2)))));
    }

    /** A new title of a picture that only stands in a text shows nowhere, so it is no news. */
    @Test
    void whatIsKnownOfThePicturesInTextsDoesNotCount() {
        VisibleJournal journal = new VisibleJournal(List.of(),
                Map.of("a", new JournalPictureResponse("a", "Map", 800, 600)), List.of(), List.of(), null, null);

        assertThat(JournalRevision.of("Alpha", journal))
                .isEqualTo(JournalRevision.of("Alpha", with(null, null)));
    }

    /** Nobody does anything when the time of a live line runs out, so nothing may look changed. */
    @Test
    void whetherALineIsLiveDoesNotCount() {
        VisibleLine line = line("a", "text", FOR_ALL, NOW);
        assertThat(JournalRevision.of(session("s", true, new VisibleLine(line.part(), NOW, true, 4))))
                .isEqualTo(JournalRevision.of(session("s", true, line)));
        assertThat(JournalRevision.of(session("s", true, line("a", " ", FOR_ALL, NOW))))
                .isEqualTo(JournalRevision.of(session("s", true)));
    }

    private static VisibleJournal with(VisibleTable table, VisibleFear fear) {
        return new VisibleJournal(List.of(), Map.of(), List.of(), List.of(), table, fear);
    }

    private static VisiblePage pageWith(JournalPageKind kind, Integer number, LocalDate date, JournalAudience audience) {
        return new VisiblePage("p", kind, "P", null, null, number, date, false, null, null, audience, NOW, 0,
                List.of(), List.of(), List.of(), List.of());
    }

    private static VisiblePage pageOf(JournalNpcResponse npc, int version) {
        return new VisiblePage("p", JournalPageKind.PERSON, "P", null, null, null, null, false, null, npc, FOR_ALL, NOW, version,
                List.of(), List.of(), List.of(), List.of());
    }
}
