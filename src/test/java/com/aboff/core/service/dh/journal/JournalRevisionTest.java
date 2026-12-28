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

    private static final JournalAudience FOR_GM = JournalAudience.of(JournalAudienceKind.GM, Set.of());

    private static final VisiblePart PART = part("a", "Debt", "text", NOW);
    private static final VisiblePart OTHER_PART = part("b", null, "more", NOW);
    private static final VisiblePin PIN = new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, "p", FOR_ALL);
    /** Both Sam and Kim are players. */
    private static final VisiblePage INN = page("p", "P", null, NOW);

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
    void whoReadsAPageAndEachPartCounts() {
        VisiblePart forSam = new VisiblePart("a", null, "text", FOR_SAM, NOW);
        VisiblePart forAll = new VisiblePart("a", null, "text", FOR_ALL, NOW);
        VisiblePart otherForAll = new VisiblePart("b", null, "text", FOR_ALL, NOW);

        assertThat(Stream.of(
                readers(FOR_GM), readers(FOR_SAM), readers(FOR_ALL),
                readers(FOR_ALL, forSam), readers(FOR_ALL, forAll), readers(FOR_ALL, otherForAll),
                readers(FOR_ALL, forAll, otherForAll), readers(FOR_ALL, forSam, otherForAll), readers(FOR_SAM, forSam)))
                .doesNotHaveDuplicates().allMatch(readers -> readers.matches("GM|[\\w-]{22}"));
    }

    @Test
    void whatNobodyReadsIsNotAmongTheReaders() {
        VisiblePart forSam = new VisiblePart("a", null, "text", FOR_SAM, NOW);
        VisiblePart forAll = new VisiblePart("a", null, "text", FOR_ALL, NOW);
        VisiblePart hidden = new VisiblePart("b", null, "text", FOR_GM, NOW);
        JournalAudience forKim = new JournalAudience(JournalAudienceKind.SOME, Set.of(8L));

        assertThat(readers(FOR_GM, forAll, hidden)).isEqualTo(readers(FOR_GM)).isEqualTo("GM");
        assertThat(readers(FOR_ALL, forAll, hidden)).isEqualTo(readers(FOR_ALL, forAll));
        assertThat(readers(forKim, forSam)).isEqualTo(readers(forKim));
        assertThat(readers(FOR_SAM, forAll)).as("everyone who has the page is Sam").isEqualTo(readers(FOR_SAM, forSam));
        assertThat(readers(FOR_ALL, new VisiblePart("b", null, "text", FOR_ALL, NOW), forSam))
                .as("in another order").isEqualTo(readers(FOR_ALL, forSam, new VisiblePart("b", null, "text", FOR_ALL, NOW)));
    }

    /** Sam, who runs the campaign for a while, reads it as a game master. */
    @Test
    void whoeverIsNoPlayerNowIsNotAmongTheReaders() {
        VisiblePart forSam = new VisiblePart("a", null, "text", FOR_SAM, NOW);
        VisiblePart forAll = new VisiblePart("a", null, "text", FOR_ALL, NOW);
        JournalAudience forBoth = new JournalAudience(JournalAudienceKind.SOME, Set.of(7L, 8L));
        JournalAudience forKim = new JournalAudience(JournalAudienceKind.SOME, Set.of(8L));
        Set<Long> kim = Set.of(8L);

        assertThat(readers(kim, FOR_SAM, forAll)).isEqualTo("GM");
        assertThat(readers(kim, forBoth, forAll)).isEqualTo(readers(forKim, forAll));
        assertThat(readers(kim, FOR_ALL, forSam)).isEqualTo(readers(FOR_ALL));
        assertThat(JournalRevision.of(pageFor(kim, FOR_SAM, forAll))).as("the revision is about whom it is for")
                .isEqualTo(JournalRevision.of(pageFor(Set.of(), FOR_SAM, forAll)));
    }

    @Test
    void aLineOrPinIsReadByWhoeverHasItsPage() {
        VisiblePage hidden = pageFor(Set.of(7L, 8L), FOR_GM);
        VisiblePage forSam = pageFor(Set.of(7L, 8L), FOR_SAM);
        VisiblePage open = pageFor(Set.of(7L, 8L), FOR_ALL);

        assertThat(JournalRevision.ofReaders(hidden, FOR_ALL)).isEqualTo("GM");
        assertThat(JournalRevision.ofReaders(open, FOR_GM)).isEqualTo("GM");
        assertThat(JournalRevision.ofReaders(pageFor(Set.of(8L), FOR_ALL), FOR_SAM)).isEqualTo("GM");
        assertThat(JournalRevision.ofReaders(forSam, FOR_ALL)).isEqualTo(JournalRevision.ofReaders(open, FOR_SAM))
                .isNotEqualTo(JournalRevision.ofReaders(open, FOR_ALL)).matches("[\\w-]{22}");
    }

    @Test
    void textsLinesAndPinsDoNotCountAmongTheReadersOfThePage() {
        VisiblePage page = page("p", "P", null, NOW, PART);

        assertThat(JournalRevision.ofReaders(page("p", "Q", "S", NOW.plusDays(1), part("a", "H", "other", NOW))))
                .isEqualTo(JournalRevision.ofReaders(page));
        assertThat(JournalRevision.ofReaders(session("s", true, line("a", "text", FOR_ALL, NOW))))
                .isEqualTo(JournalRevision.ofReaders(session("s", true)));
        assertThat(JournalRevision.ofReaders(
                map("m", "M", new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, null, FOR_ALL))))
                .isEqualTo(JournalRevision.ofReaders(map("m", "M")));
    }

    // ==================== stamps ====================

    @Test
    void theStampOfAPageIsAboutWhatIsSeenOfItAndByWhom() {
        assertThat(Stream.of(
                page("p", "P", null, NOW),
                page("q", "P", null, NOW),
                page("p", "Q", null, NOW),
                page("p", "P", "S", NOW),
                JournalExamples.pageWith(new JournalPictureResponse("a", "Map", 800, 600)),
                JournalExamples.pageWith(new JournalPictureResponse("b", "Map", 800, 600)),
                pageFor(Set.of(7L, 8L), FOR_GM),
                pageFor(Set.of(7L, 8L), FOR_SAM),
                pageFor(Set.of(8L), FOR_SAM))
                .map(JournalRevision::stampOf)).doesNotHaveDuplicates().allMatch(stamp -> stamp.matches("[\\w-]{22}"));
    }

    /** What is on it has stamps of its own, and nobody but game masters reads the title of a picture. */
    @Test
    void whatIsOnAPageDoesNotCountForItsStamp() {
        assertThat(JournalRevision.stampOf(page("p", "P", null, NOW.plusDays(1), PART)))
                .isEqualTo(JournalRevision.stampOf(page("p", "P", null, NOW)));
        assertThat(JournalRevision.stampOf(session("s", true, line("a", "text", FOR_ALL, NOW))))
                .isEqualTo(JournalRevision.stampOf(session("s", false)));
        assertThat(JournalRevision.stampOf(map("m", "M", JournalExamples.pin("a", "Inn", FOR_ALL))))
                .isEqualTo(JournalRevision.stampOf(map("m", "M")));
        assertThat(JournalRevision.stampOf(JournalExamples.pageWith(new JournalPictureResponse("a", "Map", 800, 600))))
                .isEqualTo(JournalRevision.stampOf(JournalExamples.pageWith(new JournalPictureResponse("a", "Lair", 800, 600))));
    }

    @Test
    void theStampOfAPartIsAboutItsTextsAndWhoItIsFor() {
        assertThat(Stream.of(
                PART,
                part("b", "Debt", "text", NOW),
                part("a", "Deb", "ttext", NOW),
                part("a", "Debt", "text!", NOW),
                part("a", null, "text", NOW),
                new VisiblePart("a", "Debt", "text", FOR_SAM, NOW),
                new VisiblePart("a", "Debt", "text", FOR_GM, NOW))
                .map(part -> JournalRevision.stampOf(part, INN))).doesNotHaveDuplicates();
        assertThat(JournalRevision.stampOf(part("a", "Debt", "text", NOW.plusDays(1)), INN))
                .isEqualTo(JournalRevision.stampOf(PART, INN));
    }

    @Test
    void theStampOfAPinIsAboutAllOfItAndWhoItIsFor() {
        assertThat(Stream.of(
                PIN,
                new VisiblePin("b", 0.1, 0.2, "Inn", JournalPinSign.INN, "p", FOR_ALL),
                new VisiblePin("a", 0.3, 0.2, "Inn", JournalPinSign.INN, "p", FOR_ALL),
                new VisiblePin("a", 0.1, 0.3, "Inn", JournalPinSign.INN, "p", FOR_ALL),
                new VisiblePin("a", 0.1, 0.2, "Lair", JournalPinSign.INN, "p", FOR_ALL),
                new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.BELL, "p", FOR_ALL),
                new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, "q", FOR_ALL),
                new VisiblePin("a", 0.1, 0.2, "Inn", JournalPinSign.INN, "p", FOR_SAM))
                .map(pin -> JournalRevision.stampOf(pin, INN))).doesNotHaveDuplicates();
    }

    /** Sam runs the campaign for a while. Who has the page is in the stamp of the page. */
    @Test
    void theStampOfWhatIsOnAPageIsAboutWhoIsAPlayerButNotAboutWhoHasThePage() {
        VisiblePart forSam = new VisiblePart("a", null, "text", FOR_SAM, NOW);
        VisiblePin pinForSam = JournalExamples.pin("b", "Inn", FOR_SAM);
        VisiblePage withoutSam = pageFor(Set.of(8L), FOR_ALL);
        VisiblePage hidden = pageFor(INN.playerIds(), FOR_GM);

        assertThat(JournalRevision.stampOf(forSam, withoutSam)).isNotEqualTo(JournalRevision.stampOf(forSam, INN));
        assertThat(JournalRevision.stampOf(pinForSam, withoutSam)).isNotEqualTo(JournalRevision.stampOf(pinForSam, INN));
        assertThat(JournalRevision.stampOf(PART, withoutSam)).isEqualTo(JournalRevision.stampOf(PART, INN));
        assertThat(JournalRevision.stampOf(forSam, hidden)).isEqualTo(JournalRevision.stampOf(forSam, INN));
        assertThat(JournalRevision.stampOf(pinForSam, hidden)).isEqualTo(JournalRevision.stampOf(pinForSam, INN));
    }

    @Test
    void everythingOnAPageHasAStamp() {
        VisiblePage harbor = map("m", "M", PIN);
        VisiblePage evening = session("s", true, line("l", "text", FOR_ALL, NOW));
        VisiblePage inn = page("p", "P", null, NOW, PART);

        assertThat(JournalRevision.stampsOn(harbor))
                .isEqualTo(Map.of("m", JournalRevision.stampOf(harbor), "a", JournalRevision.stampOf(PIN, harbor)));
        assertThat(JournalRevision.stampsOn(evening)).containsOnlyKeys("s", "l");
        assertThat(JournalRevision.stampsOn(inn))
                .isEqualTo(Map.of("p", JournalRevision.stampOf(inn), "a", JournalRevision.stampOf(PART, inn)));
    }

    // ==================== helpers ====================

    private static String readers(JournalAudience ofPage, VisiblePart... parts) {
        return readers(Set.of(7L, 8L), ofPage, parts);
    }

    private static String readers(Set<Long> playerIds, JournalAudience ofPage, VisiblePart... parts) {
        return JournalRevision.ofReaders(pageFor(playerIds, ofPage, parts));
    }

    private static VisiblePage pageFor(Set<Long> playerIds, JournalAudience audience, VisiblePart... parts) {
        return new VisiblePage("p", JournalPageKind.OTHER, "P", null, null, null, null, false,
                null, null, audience, NOW, 0, List.of(parts), List.of(), List.of(), List.of(), playerIds);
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
                List.of(), List.of(), List.of(), List.of(), Set.of());
    }

    private static VisiblePage pageOf(JournalNpcResponse npc, int version) {
        return new VisiblePage("p", JournalPageKind.PERSON, "P", null, null, null, null, false, null, npc, FOR_ALL, NOW, version,
                List.of(), List.of(), List.of(), List.of(), Set.of());
    }
}
