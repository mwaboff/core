package com.aboff.core.service.dh.journal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class JournalTextTest {

    private static final String OPEN = "k3x9m2qp7d4w";
    private static final String HIDDEN = "h8d2enh8d2en";

    private static String forReader(String text) {
        return JournalText.forReader(text.replace("OPEN", OPEN).replace("HIDDEN", HIDDEN), Set.of(OPEN))
                .replace(OPEN, "OPEN");
    }

    @Test
    void noTextStaysNoText() {
        assertThat(JournalText.forReader(null, Set.of())).isNull();
        assertThat(JournalText.forReader("", Set.of())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ask [Silas](page:OPEN).",
            "Ask [Silas](page:OPEN \"The innkeeper\").",
            "Ask [Silas](<page:OPEN>) or [Pell][p].\n\n[p]: page:OPEN 'The guard'",
            "Ask <page:OPEN>, `page:OPEN`, page:OPEN",
            "See page:12, [the rules](https://example.test/page:12) and [this] (aside)",
            "A list:\n- [ ] open\n- [x] done\n\n> C:\\temp\\ 100% & more $1 \\1",
            "Home page: international cooperation",
            "Emoji \uD83D\uDC09, [unclosed, closed], ](, []()"
    })
    void whatTheReaderMaySeeStaysAsTyped(String text) {
        assertThat(forReader(text)).isEqualTo(text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "Ask [Silas](page:HIDDEN).|Ask Silas.",
            "Ask [Silas](page:HIDDEN \"The (real) traitor\").|Ask Silas.",
            "Ask [Silas](page:HIDDEN 'The \\' traitor)').|Ask Silas.",
            "Ask [Silas](page:HIDDEN (The traitor)).|Ask Silas.",
            "Ask [Silas](<page:HIDDEN> \"The traitor\").|Ask Silas.",
            "Ask [Silas]( page:HIDDEN ).|Ask Silas.",
            "Ask [Silas](page:HIDDEN#debts).|Ask Silas.",
            "Ask [Silas](page:unknown).|Ask Silas.",
            "Ask [Silas](page:).|Ask Silas.",
            "Ask [Silas](PAGE:HIDDEN).|Ask Silas.",
            "Ask [Silas](page\\:HIDDEN).|Ask Silas.",
            "Ask [Silas](page&#x3a;HIDDEN).|Ask Silas.",
            "Ask [**Silas** [sic]](page:HIDDEN).|Ask **Silas** [sic].",
            "Ask [a \\] b](page:HIDDEN).|Ask a \\] b.",
            "[Silas](page:HIDDEN) and [Pell](page:OPEN)|Silas and [Pell](page:OPEN)",
            "[Pell](page:OPEN \"page:HIDDEN\")|[Pell](page:OPEN \"\")",
            "[[Silas](page:HIDDEN)](page:HIDDEN)|Silas"
    })
    void aLinkToAHiddenPageBecomesItsWords(String text, String expected) {
        assertThat(forReader(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "A ![map](picture:HIDDEN \"The map\") here|A  here",
            "[![map](picture:HIDDEN)](page:OPEN)|[](page:OPEN)",
            "[the map](picture:HIDDEN)|the map"
    })
    void anUnknownPictureGoes(String text, String expected) {
        assertThat(forReader(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "<page:HIDDEN>.|.",
            "Look at page:HIDDEN.|Look at .",
            "Look at `page:HIDDEN`|Look at ``",
            "[r]: page:HIDDEN \"The traitor\"|''",
            "> [r]: <page:HIDDEN> (The traitor) |'>  '",
            "[never closed](page:HIDDEN|[never closed](",
            "\\[no link](page:HIDDEN)|\\[no link]()"
    })
    void nothingIsLeftOfAnyOtherReferenceToAHiddenPage(String text, String expected) {
        assertThat(forReader(text)).isEqualTo(expected);
    }

    @Test
    void theTitleOfADefinitionMayStandOnTheNextLine() {
        assertThat(forReader("[Silas][r]\n\n[r]: page:HIDDEN\n  \"The traitor\"\nMore"))
                .isEqualTo("[Silas][r]\n\n\nMore");
    }

    @Test
    void aLinkThatIsNeverClosedDoesNotTakeTheNextParagraphWithIt() {
        assertThat(forReader("[Silas](page:HIDDEN \"The\n\nNext) paragraph"))
                .isEqualTo("[Silas]( \"The\n\nNext) paragraph");
    }

    @Test
    void theLongestTextIsReadWithoutTrouble() {
        for (String repeated : new String[] {"[", "]", "\\", "[](page:HIDDEN \"", "[](page:HIDDEN (", "![", "<page:"}) {
            String text = repeated.repeat(50_000 / repeated.length());
            assertThat(forReader(text)).doesNotContain(HIDDEN);
        }
    }

    @Test
    void mentionsFindsAPageHoweverItIsWritten() {
        assertThat(JournalText.mentions("[Silas](page:" + OPEN + ")", OPEN)).isTrue();
        assertThat(JournalText.mentions("<page:" + OPEN + ">", OPEN)).isTrue();
        assertThat(JournalText.mentions("[r]: page:" + OPEN + " 'Silas'", OPEN)).isTrue();
    }

    @Test
    void mentionsFindsNothingElse() {
        assertThat(JournalText.mentions("[Silas](page:" + HIDDEN + ")", OPEN)).isFalse();
        assertThat(JournalText.mentions("![map](picture:" + OPEN + ")", OPEN)).isFalse();
        assertThat(JournalText.mentions(OPEN, OPEN)).isFalse();
    }
}
