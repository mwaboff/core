package com.aboff.core.service.dh.journal;

import com.aboff.core.service.dh.journal.JournalText.Targets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class JournalTextTest {

    private static final String OPEN = "k3x9m2qp7d4w";
    private static final String HIDDEN = "h8d2enh8d2en";
    private static final String SHOWN = "p7c2urp7c2ur";
    private static final Targets VISIBLE = new Targets(Set.of(OPEN), Set.of(SHOWN));

    private static String forReader(String text) {
        return JournalText.forReader(text.replace("OPEN", OPEN).replace("HIDDEN", HIDDEN).replace("SHOWN", SHOWN), VISIBLE)
                .replace(OPEN, "OPEN").replace(SHOWN, "SHOWN");
    }

    // ==================== what stays ====================

    @Test
    void noTextStaysNoText() {
        assertThat(JournalText.forReader(null, Targets.NONE)).isNull();
        assertThat(JournalText.forReader("", Targets.NONE)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Ask [Silas](page:OPEN).",
            "Ask [Silas](page:OPEN \"The innkeeper\").",
            "Ask [Silas](<page:OPEN>) or [Pell][p].\n\n[p]: page:OPEN 'The guard'",
            "Ask <page:OPEN>, `page:OPEN`, page&#58;OPEN, PAGE:OPEN",
            "A ![map](picture:SHOWN \"The map\") and ![map][m]\n\n[m]: picture:SHOWN",
            "See page:12, [the rules](https://example.test/page:12) and [this] (aside)",
            "Front page: investigating the murder",
            "Page:\nEntertainment",
            "The last page: 100% true & more\npicture: a harbor, page",
            "A list:\n- [ ] open\n- [x] done\n\n> C:\\temp\\ 100% & more $1 \\1",
            "Emoji \uD83D\uDC09, [unclosed, closed], ](, []()\n\n\n  \nEnd\n"
    })
    void whatTheReaderMaySeeStaysAsTyped(String text) {
        assertThat(forReader(text)).isEqualTo(text);
    }

    // ==================== ordinary links ====================

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "Ask [Silas](page:HIDDEN).|Ask Silas.",
            "Ask [Silas](page:HIDDEN \"The (real) traitor\").|Ask Silas.",
            "Ask [Silas](page:HIDDEN 'The \"traitor\"').|Ask Silas.",
            "Ask [Silas](page:HIDDEN (The traitor)).|Ask Silas.",
            "Ask [Silas]( page:HIDDEN ).|Ask Silas.",
            "Ask [Silas](page:unknown).|Ask Silas.",
            "Ask [Silas](page:).|Ask Silas.",
            "Ask [Silas](PAGE:HIDDEN).|Ask Silas.",
            "Ask [**Silas** [sic]](page:HIDDEN).|Ask **Silas** [sic].",
            "Ask [a \\] b](page:HIDDEN).|Ask a \\] b.",
            "[Silas](page:HIDDEN) and [Pell](page:OPEN)|Silas and [Pell](page:OPEN)",
            "[[Silas](page:HIDDEN)](page:HIDDEN)|Silas"
    })
    void aLinkToAHiddenPageBecomesItsWords(String text, String expected) {
        assertThat(forReader(text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, value = {
            "A ![map](picture:HIDDEN \"The map\") here|A  here",
            "[![map](picture:HIDDEN)](page:OPEN)|[](page:OPEN)",
            "[the map](picture:HIDDEN)|the map",
            "A ![map](picture:OPEN) here|A  here",
            "Ask [Silas](page:SHOWN)|Ask Silas"
    })
    void anUnknownPictureGoes(String text, String expected) {
        assertThat(forReader(text)).isEqualTo(expected);
    }

    // ==================== everything else ====================

    @ParameterizedTest
    @ValueSource(strings = {
            "Ask [Silas](page:HIDDEN#a(b)c \"secret\")",
            "Ask [Silas](page:HIDDEN(x) \"secret\")",
            "Ask [Silas](page:HIDDEN\\) \"secret\")",
            "Ask [Silas](page:HIDDEN 'the \\' secret')",
            "Ask [Silas](<page:HIDDEN> \"secret\")",
            "Ask [Silas](p&#97;ge:HIDDEN \"secret\")",
            "Ask [Silas](page&#x3A;HIDDEN \"secret\")",
            "Ask [Silas](page&amp;colon;HIDDEN \"secret\")",
            "Ask [Silas](p%61ge%3aHIDDEN \"secret\")",
            "Ask [Silas](page\\:HIDDEN \"secret\")",
            "Ask [Silas](pa\u200Bge:&Tab;HIDDEN \"secret\")",
            "Ask [Silas](page:&#104;8d2enh8d2en \"secret\")",
            "Ask [Silas](page: HIDDEN \"secret\")",
            "Ask [Pell](page:OPEN \"page:HIDDEN secret\")",
            "[r]: page:HIDDEN \"secret\"",
            "[r]: page:HIDDEN#a(b) \"secret\"",
            "[r]: <page:HIDDEN#a b> \"secret\"",
            "> [r]: <page:HIDDEN> (secret)",
            "<page:HIDDEN>",
            "`page:HIDDEN`",
            "It's page:HIDDEN",
            "[never closed page:HIDDEN]",
            "[r]: page:HIDDEN\n  \"secret\"",
            "> [r]:\n> page:HIDDEN\n> \"secret\"",
            "[the secret]:\npage:HIDDEN",
            "[the\nsecret]: page:HIDDEN",
            "[r]: page:HIDDEN \"the\nsecret\"",
            "[r]: page:HIDDEN 'the\nsecret'",
            "[r]: page:HIDDEN (the\nsecret)",
            "[Silas](page:HIDDEN\n\"secret\")",
            "[Silas](page:HIDDEN \"the\nsecret\")",
            "[Silas](\npage:HIDDEN\n'secret')",
            "[Silas](page:HIDDEN\\)\n\"secret\")",
            "[Silas](page:HIDDEN \"never closed\nsecret",
            "<a title=\"secret\"\nhref=\"page:HIDDEN\">Silas</a>",
            "[a `]` b](page:HIDDEN \"secret\")",
            "page:\nHIDDEN secret"
    })
    void aParagraphWithAnyOtherReferenceToAHiddenPageGoes(String reference) {
        assertThat(forReader("Before\n\n" + reference + "\n\nAfter")).isEqualTo("Before\n\n\nAfter");
        assertThat(forReader("Before\n\nA line\n" + reference + "\nA line\n\nAfter")).isEqualTo("Before\n\n\nAfter");
        assertThat(forReader(reference)).isEmpty();
    }

    @Test
    void theVisibleWordsOfAReferenceLinkStay() {
        assertThat(forReader("[Silas][r] waits\n\n[r]: page:HIDDEN\n\"secret\"\n\nMore"))
                .isEqualTo("[Silas][r] waits\n\n\nMore");
    }

    /** Every head with every address and every title, on one line or on several. */
    @Test
    void noTitleIsLeftInAnyCombination() {
        String[] heads = {"[Silas](", "![Silas](", "[a `]` b](", "[a [b] c](", "[r]: ", "> [r]: ", "- [Silas]("};
        String[] addresses = {"page:HIDDEN", "<page:HIDDEN>", "page:HIDDEN#x", "page:HIDDEN(x)", "page:HIDDEN\\)",
                "page&#58;HIDDEN", "&#112;age:HIDDEN", "page%3AHIDDEN", "pa\\ge\\:HIDDEN", "picture:HIDDEN"};
        String[] gaps = {" ", "\n", "\n  ", "\n> "};
        String[] titles = {"\"SECRET\"", "'SECRET'", "(SECRET)", "\"a\nSECRET\"", "'a\nSECRET'", "(a\nSECRET)",
                "\"a \\\" SECRET\"", "'it\\'s SECRET'"};
        for (String head : heads) {
            for (String address : addresses) {
                for (String gap : gaps) {
                    for (String title : titles) {
                        String text = head + address + gap + title + (head.endsWith("(") ? ")" : "");
                        assertThat(forReader("Before\n\n" + text + "\n\nAfter")).as(text)
                                .startsWith("Before\n").endsWith("\nAfter").doesNotContain("SECRET", HIDDEN);
                    }
                }
            }
        }
    }

    @Test
    void theLongestTextIsReadWithoutTrouble() {
        for (String repeated : new String[] {"[", "]", "\\", "[](page:HIDDEN \"", "[](page:HIDDEN (", "![", "<page:",
                "&amp;", "&#", "%25", "page ", "page:HIDDEN\n", "\n", "'"}) {
            String text = repeated.repeat(50_000 / repeated.length());
            assertThat(forReader(text)).doesNotContain(HIDDEN);
        }
    }

    // ==================== plain text ====================

    @ParameterizedTest
    @CsvSource(delimiter = '|', ignoreLeadingAndTrailingWhitespace = false, quoteCharacter = '~', value = {
            "Ask [Silas](page:HIDDEN \"secret\") or [Pell](page:OPEN)|Ask Silas or Pell",
            "A ![map](picture:HIDDEN) here|A here",
            "[The **rules**](https://example.test/a(b)) and [more](<https://example.test> \"secret\")|The rules and more",
            "**Bold**, *italic*, __bold__, _italic_, `code`|Bold, italic, bold, italic, code",
            "2 * 3, snake_case, \\*star\\*, a \\_ b|2 * 3, snake_case, *star*, a _ b",
            "C:\\temp costs $1|C:\\temp costs $1",
            "'quoted' <b>typed</b> & \"more\"|'quoted' <b>typed</b> & \"more\""
    })
    void plainTextIsTheWordsAReaderSees(String text, String expected) {
        assertThat(JournalText.plain(text.replace("OPEN", OPEN).replace("HIDDEN", HIDDEN))).isEqualTo(expected);
    }

    @Test
    void plainTextIsOneLineWithoutSignsAtTheStartOfLines() {
        assertThat(JournalText.plain("""
                # The *flood*

                > It rained.
                > - [x] boats
                * nets
                1. first

                ---

                | Who | Where |
                |-----|:-----:|
                | Pell | Inn |

                ```text
                code
                ```
                ~~gone~~

                [r]: https://example.test "secret"
                """)).isEqualTo("The flood It rained. boats nets 1. first Who Where Pell Inn code gone");
    }

    @Test
    void plainTextOfNothingIsNothing() {
        assertThat(JournalText.plain("")).isEmpty();
        assertThat(JournalText.plain("![map](picture:" + HIDDEN + ")\n\n---\n")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"[", "]", "](", "[a](b", "(a)", "[](", "[](page:x \"", "*", "_", "a_", "_ ", "~", "`", "|",
            "\\", "> ", "- ", "-", "[a]: ", "!", "&", "&#", "%", "page", "page:", "page: ", "'", "\"", "\n", " ", "\t"})
    void theLongestTextIsReadQuickly(String repeated) {
        String row = repeated.repeat(50_000 / repeated.length());
        for (String text : new String[] {row, "a" + row + "b", "[x](" + row + "b", "page" + row + "b"}) {
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
                JournalText.plain(text);
                JournalText.forReader(text, Targets.NONE);
                JournalText.mentions(text, OPEN);
            });
        }
    }

    @Test
    void aShortTextIsItsOwnExcerpt() {
        assertThat(JournalText.excerpt("He owes Pell money", 8)).isEqualTo("He owes Pell money");
        assertThat(JournalText.excerpt("", 0)).isEmpty();
    }

    @Test
    void anExcerptIsCutBetweenWordsAroundThePosition() {
        String text = "word ".repeat(40) + "debt " + "more ".repeat(40).strip();

        String excerpt = JournalText.excerpt(text, text.indexOf("debt"));

        assertThat(excerpt).startsWith("…word ").contains(" debt ").endsWith(" more…").hasSizeBetween(100, 122);
        assertThat(JournalText.excerpt(text, 0)).startsWith("word word").endsWith("word…");
        assertThat(JournalText.excerpt(text, text.length() - 4)).startsWith("…more").endsWith("more");
    }

    @Test
    void anExcerptNeverHoldsHalfACharacter() {
        String dragons = "\uD83D\uDC09".repeat(200);
        for (int position = 0; position < 200; position++) {
            String excerpt = JournalText.excerpt(dragons, position).replace("…", "");
            assertThat(excerpt).matches("(\uD83D\uDC09)+");
        }
    }

    // ==================== withoutLinks ====================

    @Test
    void aTextWithoutLinksHasTheirWordsOnly() {
        assertThat(JournalText.withoutLinks("[Silas](page:%s) owes [Pell](page:%s) ![map](picture:p4) money".formatted(OPEN, HIDDEN)))
                .isEqualTo("Silas owes Pell  money");
        assertThat(JournalText.withoutLinks("The river runs *ba")).isEqualTo("The river runs *ba");
    }

    /** Nobody should watch an address being typed, and the text must not vanish meanwhile. */
    @Test
    void anAddressThatIsStillBeingTypedIsCutOff() {
        String link = "Ask [Silas](page:%s".formatted(HIDDEN);
        for (int length = link.indexOf('(') + 1; length <= link.length(); length++) {
            assertThat(JournalText.withoutLinks(link.substring(0, length))).isEqualTo("Ask Silas");
        }
        assertThat(JournalText.withoutLinks("Ask [Silas](pa\nLater")).isEqualTo("Ask Silas\nLater");
        assertThat(JournalText.withoutLinks(link + " \"MARK")).isEqualTo("Ask Silas");
    }

    // ==================== mentions ====================

    @Test
    void mentionsFindsAPageHoweverItIsWritten() {
        assertThat(JournalText.mentions("[Silas](page:" + OPEN + ")", OPEN)).isTrue();
        assertThat(JournalText.mentions("[Silas](page&#58;" + OPEN + ")", OPEN)).isTrue();
        assertThat(JournalText.mentions("<page:" + OPEN + ">", OPEN)).isTrue();
        assertThat(JournalText.mentions("[r]: page:" + OPEN + " 'Silas'", OPEN)).isTrue();
    }

    @Test
    void mentionsFindsNothingElse() {
        assertThat(JournalText.mentions("[Silas](page:" + HIDDEN + ")", OPEN)).isFalse();
        assertThat(JournalText.mentions("![map](picture:" + OPEN + ")", OPEN)).isFalse();
        assertThat(JournalText.mentions(OPEN, OPEN)).isFalse();
    }

    // ==================== pictures ====================

    @Test
    void picturesAreFoundHoweverTheyAreWritten() {
        for (String reference : new String[] {"![map](picture:SHOWN)", "![map](PICTURE:SHOWN 'The map')",
                "![map][m]\n\n[m]: picture:SHOWN", "![map](picture&#58;SHOWN)", "![map](pic%74ure:SHOWN)",
                "[![map](picture:SHOWN)](page:OPEN)"}) {
            assertThat(JournalText.pictures(reference.replace("SHOWN", SHOWN).replace("OPEN", OPEN)))
                    .as(reference).containsExactly(SHOWN);
        }
        assertThat(JournalText.pictures("![a](picture:" + SHOWN + ") ![b](picture:" + HIDDEN + ")"))
                .containsExactlyInAnyOrder(SHOWN, HIDDEN);
    }

    @Test
    void nothingElseIsAPicture() {
        assertThat(JournalText.pictures("[Silas](page:" + OPEN + ") " + SHOWN + " picture:x")).isEmpty();
        assertThat(JournalText.pictures("![map](picture:" + SHOWN + "x)")).doesNotContain(SHOWN);
    }
}
