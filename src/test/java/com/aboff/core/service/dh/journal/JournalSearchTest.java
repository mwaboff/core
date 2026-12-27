package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.stream.IntStream;

import static com.aboff.core.service.dh.journal.JournalExamples.FOR_ALL;
import static com.aboff.core.service.dh.journal.JournalExamples.FOR_SAM;
import static com.aboff.core.service.dh.journal.JournalExamples.NOW;
import static com.aboff.core.service.dh.journal.JournalExamples.journal;
import static com.aboff.core.service.dh.journal.JournalExamples.map;
import static com.aboff.core.service.dh.journal.JournalExamples.page;
import static com.aboff.core.service.dh.journal.JournalExamples.part;
import static com.aboff.core.service.dh.journal.JournalExamples.pin;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JournalSearchTest {

    private static final VisiblePage SILAS = page("silas", "Silas", "Runs the inn", NOW,
            part("looks", null, "Tall, with a **grey** beard", NOW),
            part("debt", "A debt", "He owes [Pell](page:q8d4wk3x9m2q) money", NOW));

    @Test
    void theBestPlaceComesFirst() {
        VisibleJournal journal = journal(
                page("text", "A", null, NOW, part("t", null, "the bell rings", NOW)),
                page("heading", "B", null, NOW, part("h", "The bell", "It rings", NOW)),
                page("summary", "C", "Near the bell", NOW),
                map("label", "Map", pin("x", null, FOR_ALL), pin("l", "The bell", FOR_SAM)),
                page("title", "The bell", null, NOW),
                page("none", "D", "Nothing", NOW, part("n", "No", "nothing", NOW)));

        assertThat(JournalSearch.find(journal, "bell")).extracting(hit -> hit.page().id())
                .containsExactly("title", "summary", "heading", "text", "label");
    }

    @Test
    void theLabelOfAPinIsFoundOnItsMap() {
        VisibleJournal journal = journal(map("m", "The Harbor", pin("a", "The inn", FOR_SAM), pin("b", "[Bell]", FOR_ALL)));

        assertThat(JournalSearch.find(journal, "harbor inn")).singleElement().satisfies(hit -> {
            assertThat(hit.part()).isNull();
            assertThat(hit.snippet()).isEqualTo("The inn");
            assertThat(hit.audience()).isEqualTo(FOR_SAM);
        });
        assertThat(JournalSearch.find(journal, "[bell")).extracting(JournalSearch.Hit::snippet).containsExactly("[Bell]");
        assertThat(JournalSearch.find(journal, "inn bell")).isEmpty();
    }

    @Test
    void aPageIsFoundOnceAtItsBestPlace() {
        VisibleJournal journal = journal(page("p", "A", null, NOW,
                part("text", null, "bell", NOW), part("heading", "Bell", "bell", NOW)));

        assertThat(JournalSearch.find(journal, "bell")).singleElement()
                .extracting(hit -> hit.part().id()).isEqualTo("heading");
    }

    @ParameterizedTest
    @CsvSource({
            "silas,", "inn silas,", "runs,", "GREY,looks", "eard,looks", "debt,debt", "silas debt,debt",
            "debt money,debt", "pell owes,debt"
    })
    void everyWordHasToOccur(String query, String partId) {
        assertThat(JournalSearch.find(journal(SILAS), query)).singleElement()
                .satisfies(hit -> assertThat(hit.part() == null ? null : hit.part().id()).isEqualTo(partId));
    }

    @ParameterizedTest
    @ValueSource(strings = {"silas bell", "grey money", "q8d4wk3x9m2q", "page:", "**", "inn beard"})
    void whatIsNotTogetherInOnePlaceIsNotFound(String query) {
        assertThat(JournalSearch.find(journal(SILAS), query)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "Éloïse,eloise", "Eloise,ÉLOÏSE", "E\u0301loi\u0308se,Éloïse", "Éloïse,E\u0301loi\u0308se",
            "Ёлка,елка", "\uD83D\uDC09 lair,\uD83D\uDC09", "Straße,straße"
    })
    void caseAndAccentsDoNotMatter(String title, String query) {
        assertThat(JournalSearch.find(journal(page("p", title, null, NOW)), query)).hasSize(1);
    }

    @Test
    void differentKoreanLettersStayDifferent() {
        assertThat(JournalSearch.find(journal(page("p", "하늘", null, NOW)), "호늘")).isEmpty();
    }

    @Test
    void theSnippetShowsTheFirstOfTheWords() {
        String text = "x ".repeat(200) + "E\u0301loi\u0308se owes money " + "y ".repeat(200);
        VisibleJournal journal = journal(page("p", "A", null, NOW, part("t", "Debts", text, NOW)));

        assertThat(JournalSearch.find(journal, "money eloise").getFirst().snippet())
                .contains("Éloïse owes money").startsWith("…").endsWith("…").hasSizeLessThan(125);
    }

    @Test
    void theSnippetNamesTheHeadingAndHasNoMarkdown() {
        assertThat(JournalSearch.find(journal(SILAS), "debt").getFirst().snippet())
                .isEqualTo("A debt: He owes Pell money");
        assertThat(JournalSearch.find(journal(SILAS), "beard").getFirst().snippet())
                .isEqualTo("Tall, with a grey beard");
    }

    @Test
    void aTitleComesWithTheSummaryIfThereIsOne() {
        assertThat(JournalSearch.find(journal(SILAS), "silas").getFirst().snippet()).isEqualTo("Runs the inn");
        assertThat(JournalSearch.find(journal(page("p", "Pell", null, NOW)), "pell").getFirst().snippet()).isNull();
    }

    @Test
    void aPartMayHaveNothingButAHeading() {
        VisibleJournal journal = journal(page("p", "A", null, NOW, part("only-heading", "Bell", "", NOW)));

        assertThat(JournalSearch.find(journal, "bell").getFirst().snippet()).isEqualTo("Bell");
    }

    @Test
    void onlyTheBestTwentyAreFound() {
        VisiblePage[] pages = IntStream.range(0, 25)
                .mapToObj(i -> page("p" + i, i == 24 ? "Bell" : "A", "bell", NOW))
                .toArray(VisiblePage[]::new);

        List<JournalSearch.Hit> hits = JournalSearch.find(journal(pages), "bell");

        assertThat(hits).hasSize(20);
        assertThat(hits.getFirst().page().id()).isEqualTo("p24");
        assertThat(hits.getLast().page().id()).isEqualTo("p18");
    }

    @Test
    void theQueryHasTwoToAHundredCharacters() {
        VisibleJournal journal = journal(SILAS);
        for (String query : new String[] {"", " a ", "a".repeat(101)}) {
            assertThatThrownBy(() -> JournalSearch.find(journal, query))
                    .isInstanceOf(InvalidFieldException.class).extracting("field").isEqualTo("q");
        }
        assertThat(JournalSearch.find(journal, " si ")).hasSize(1);
        assertThat(JournalSearch.find(journal, "a".repeat(100))).isEmpty();
    }
}
