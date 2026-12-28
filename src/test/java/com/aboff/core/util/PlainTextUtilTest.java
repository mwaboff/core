package com.aboff.core.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class PlainTextUtilTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "  indented, with trailing spaces  \n\n",
            "HP < 5 & <secret door>",
            "&lt;b&gt; &amp;lt; &nbsp; &copy;",
            "<script>alert(1)</script> [x](javascript:alert(1))",
            "# Heading\n\n**bold**\t`x <= y`",
            "Émile says “hi”\u00A0— 龍 \uD83D\uDC09"
    })
    void tidy_OrdinaryText_IsUnchanged(String typed) {
        assertThat(PlainTextUtil.tidy(typed)).isEqualTo(typed);
    }

    @Test
    void tidy_Null_ReturnsNull() {
        assertThat(PlainTextUtil.tidy(null)).isNull();
    }

    @Test
    void tidy_WindowsAndOldMacLineEndings_BecomeLineFeeds() {
        assertThat(PlainTextUtil.tidy("one\r\ntwo\rthree\nfour\r\r\nfive")).isEqualTo("one\ntwo\nthree\nfour\n\nfive");
    }

    @Test
    void tidy_ControlCharacters_AreRemovedExceptTabAndLineFeed() {
        assertThat(PlainTextUtil.tidy("a\u0000b\u0007c\u001Bd\u007Fe\tf\ng")).isEqualTo("abcde\tf\ng");
    }

    @Test
    void tidy_HalfAnEmoji_IsRemovedAndWholeOnesStay() {
        assertThat(PlainTextUtil.tidy("\uDC09 whole \uD83D\uDC09 cut \uD83D")).isEqualTo(" whole \uD83D\uDC09 cut ");
    }

    @Test
    void tidyLine_TextWithSpacesAround_KeepsTheTextOnly() {
        assertThat(PlainTextUtil.tidyLine(" \tThe old\u0007 inn\r\n")).isEqualTo("The old inn");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " \t\r\n", "\u0007"})
    void tidyLine_NothingToRead_ReturnsNull(String typed) {
        assertThat(PlainTextUtil.tidyLine(typed)).isNull();
    }
}
