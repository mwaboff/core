package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalSeen;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

import static com.aboff.core.service.dh.journal.JournalExamples.FOR_ALL;
import static com.aboff.core.service.dh.journal.JournalExamples.FOR_SAM;
import static com.aboff.core.service.dh.journal.JournalExamples.NOW;
import static com.aboff.core.service.dh.journal.JournalExamples.journal;
import static com.aboff.core.service.dh.journal.JournalExamples.line;
import static com.aboff.core.service.dh.journal.JournalExamples.page;
import static com.aboff.core.service.dh.journal.JournalExamples.part;
import static com.aboff.core.service.dh.journal.JournalExamples.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JournalNewsTest {

    private static final LocalDateTime YESTERDAY = NOW.minusDays(1);
    private static final LocalDateTime LAST_WEEK = NOW.minusDays(7);
    private static final LocalDateTime LONG_AGO = NOW.minusDays(15);
    private static final JournalViewer SAM = new JournalViewer(1L, 7L, false);

    @Mock
    private JournalSeenRepository seenRepository;

    private JournalNews journalNews;

    @BeforeEach
    void setUp() {
        journalNews = new JournalNews(seenRepository, Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }

    @Test
    void aPageNeverOpenedIsNewAsAWhole() {
        assertThat(news(page("p", "P", null, LAST_WEEK, part("a", null, "", YESTERDAY)))).containsExactly("p");
        assertThat(news(page("p", "P", null, LONG_AGO, part("a", null, "", YESTERDAY)))).containsExactly("p");
    }

    @Test
    void aPageThatWasOpenedIsNotNewAgain() {
        opened("p", LAST_WEEK);

        assertThat(news(page("p", "P", null, YESTERDAY, part("a", null, "", LONG_AGO)))).isEmpty();
    }

    @Test
    void aPartGivenAfterThePageWasOpenedIsNew() {
        opened("p", LAST_WEEK);

        assertThat(news(page("p", "P", null, LONG_AGO,
                part("before", null, "", LAST_WEEK.minusDays(1)),
                part("same-moment", null, "", LAST_WEEK),
                part("after", null, "", LAST_WEEK.plusDays(1)),
                part("latest", null, "", YESTERDAY)))).containsExactly("p/latest");
    }

    @Test
    void aLineIsNewOnlyIfItIsForThePlayerAlone() {
        opened("s", LAST_WEEK);

        assertThat(news(session("s", true, line("everyone", "text", FOR_ALL, YESTERDAY)))).isEmpty();
        assertThat(news(session("s", true,
                line("sam", "text", FOR_SAM, YESTERDAY), line("everyone", "text", FOR_ALL, NOW)))).containsExactly("s/sam");
    }

    @Test
    void theRunningSessionIsNotNewBecauseOfLinesForEveryone() {
        VisiblePage tonight = session("s", true, line("a", "text", FOR_ALL, YESTERDAY), line("b", "text", FOR_ALL, NOW));

        assertThat(news(tonight)).isEmpty();
        opened("s", LAST_WEEK);
        assertThat(news(tonight)).isEmpty();
    }

    @Test
    void whatElseIsOnTheRunningSessionIsNew() {
        VisibleLine forEveryone = line("everyone", "text", FOR_ALL, YESTERDAY);
        VisiblePage withLine = session("line", true, forEveryone, line("sam", "text", FOR_SAM, NOW));
        VisiblePage withPart = session("part", true, List.of(partForSam("sam", NOW)), forEveryone);
        VisiblePage withPartForEveryone = session("recap", true, List.of(part("a", null, "", NOW)), forEveryone);

        assertThat(items(withLine, withPart, withPartForEveryone))
                .extracting(item -> item.page().id(), JournalNews.Item::part, JournalNews.Item::isForSome)
                .containsExactlyInAnyOrder(tuple("line", null, true), tuple("part", null, true), tuple("recap", null, false));
        opened("line", YESTERDAY);
        assertThat(news(withLine)).containsExactly("line/sam");
        opened("part", YESTERDAY);
        assertThat(news(withPart)).containsExactly("part/sam");
    }

    @Test
    void aSessionThatHasEndedIsNewUntilItIsOpened() {
        VisiblePage lastNight = session("s", false, line("everyone", "text", FOR_ALL, NOW));

        assertThat(news(lastNight)).containsExactly("s");
        opened("s", YESTERDAY);
        assertThat(news(lastNight)).isEmpty();
    }

    @Test
    void nothingIsNewForLongerThanTwoWeeks() {
        assertThat(news(
                page("last-moment", "A", null, NOW.minusDays(14)),
                page("too-old", "B", null, NOW.minusDays(14).minusNanos(1000), part("a", null, "", LONG_AGO))))
                .containsExactly("last-moment");

        opened("p", LONG_AGO.minusDays(1));
        assertThat(news(page("p", "P", null, LONG_AGO, part("a", null, "", LONG_AGO)))).isEmpty();
    }

    @Test
    void theLatestComesFirst() {
        opened("part", LAST_WEEK);

        assertThat(news(
                page("older", "A", null, LAST_WEEK),
                page("part", "B", null, LONG_AGO, part("a", null, "", NOW)),
                page("newer", "C", null, YESTERDAY))).containsExactly("part/a", "newer", "older");
    }

    @Test
    void whatOnlySomeHaveComesBeforeTheLatest() {
        opened("part", LAST_WEEK);

        assertThat(news(
                page("latest", "A", null, NOW),
                page("yesterday", "B", null, YESTERDAY),
                page("part", "C", null, LONG_AGO, partForSam("sam", LAST_WEEK.plusDays(1))),
                page("never-opened", "D", null, LAST_WEEK, partForSam("sam", LAST_WEEK))))
                .containsExactly("part/sam", "never-opened", "latest", "yesterday");
    }

    @Test
    void ofSeveralNewPartsTheOneForSomeIsNamed() {
        opened("p", LAST_WEEK);

        assertThat(news(page("p", "P", null, LONG_AGO,
                partForSam("older", LAST_WEEK.plusDays(1)),
                partForSam("newer", LAST_WEEK.plusDays(2)),
                part("everyone", null, "", YESTERDAY)))).containsExactly("p/newer");
    }

    @Test
    void aPartForSomeThatIsNoLongerNewDoesNotHideTheOthers() {
        opened("p", LONG_AGO.minusDays(1));

        assertThat(items(page("p", "P", null, LONG_AGO.minusDays(2),
                partForSam("too-old", LONG_AGO), part("everyone", null, "", YESTERDAY))))
                .singleElement().satisfies(item -> {
                    assertThat(item.part().id()).isEqualTo("everyone");
                    assertThat(item.isForSome()).isFalse();
                });
    }

    @Test
    void aPageForEveryoneIsForSomeOnceSomethingNewOnItIs() {
        assertThat(items(page("p", "P", null, YESTERDAY, part("a", null, "", YESTERDAY))))
                .singleElement().extracting(JournalNews.Item::isForSome).isEqualTo(false);
        assertThat(items(page("p", "P", null, YESTERDAY, partForSam("a", YESTERDAY))))
                .singleElement().extracting(JournalNews.Item::isForSome).isEqualTo(true);

        opened("p", LAST_WEEK);
        assertThat(items(page("p", "P", null, LONG_AGO,
                partForSam("read", LAST_WEEK.minusDays(1)), part("everyone", null, "", YESTERDAY))))
                .singleElement().extracting(JournalNews.Item::isForSome).isEqualTo(false);
    }

    @Test
    void aGameMasterHasNoNews() {
        assertThat(journalNews.of(new JournalViewer(1L, 5L, true), journal(page("p", "P", null, NOW)))).isEmpty();
        verifyNoInteractions(seenRepository);
    }

    private void opened(String pageId, LocalDateTime seenAt) {
        when(seenRepository.findOfPlayer(1L, 7L))
                .thenReturn(List.of(new JournalSeen(null, JournalPage.builder().id(pageId).build(), seenAt)));
    }

    private static VisiblePart partForSam(String id, LocalDateTime givenAt) {
        return new VisiblePart(id, null, "", FOR_SAM, givenAt);
    }

    private List<JournalNews.Item> items(VisiblePage... pages) {
        return journalNews.of(SAM, journal(pages));
    }

    /** The news as "page" or "page/part". */
    private Stream<String> news(VisiblePage... pages) {
        return items(pages).stream()
                .map(item -> item.page().id() + (item.part() == null ? "" : "/" + item.part().id()));
    }
}
