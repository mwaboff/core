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
    void aGameMasterHasNoNews() {
        assertThat(journalNews.of(new JournalViewer(1L, 5L, true), journal(page("p", "P", null, NOW)))).isEmpty();
        verifyNoInteractions(seenRepository);
    }

    private void opened(String pageId, LocalDateTime seenAt) {
        when(seenRepository.findOfPlayer(1L, 7L))
                .thenReturn(List.of(new JournalSeen(null, JournalPage.builder().id(pageId).build(), seenAt)));
    }

    /** The news as "page" or "page/part". */
    private Stream<String> news(VisiblePage... pages) {
        return journalNews.of(SAM, journal(pages)).stream()
                .map(item -> item.page().id() + (item.part() == null ? "" : "/" + item.part().id()));
    }
}
