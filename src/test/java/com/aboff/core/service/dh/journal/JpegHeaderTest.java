package com.aboff.core.service.dh.journal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;

import static com.aboff.core.service.dh.journal.TestPictures.jpeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JpegHeaderTest {

    // Most examples are the start of a gray picture, 3 wide and 2 high: FFC0 000B 08 0002 0003 01 011100.

    @Test
    void theSizeOfARealPictureIsRead() throws IOException {
        assertThat(JpegHeader.read(new ByteArrayInputStream(jpeg(320, 200)))).contains(new JpegHeader(320, 200));
        assertThat(JpegHeader.read(new ByteArrayInputStream(jpeg(1, 1)))).contains(new JpegHeader(1, 1));
    }

    @ParameterizedTest
    @CsvSource({
            "FFD8 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFC1 000B 08 0002 0003 01 011100",
            "FFD8 FFC2 000B 08 0002 0003 01 011100",
            "FFD8 FFE1 0004 FFC0 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFC4 0004 0000 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFE0 0002 FFFFFFC0 000B 08 0002 0003 01 011100"
    })
    void theSizeIsFoundBehindOtherSegments(String hex) throws IOException {
        assertThat(read(hex)).contains(new JpegHeader(3, 2));
    }

    @ParameterizedTest
    @CsvSource({
            "''",
            "FF",
            "FFD8",
            "FFD8 FF",
            "FFD8 FFC0",
            "FFD8 FFC0 000B 08 0002",
            "FFD9 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 00C0 000B 08 0002 0003 01 011100",
            "FFD8 FFC0 000C 08 0002 0003 01 011100",
            "FFD8 FFC0 000B 0C 0002 0003 01 011100",
            "FFD8 FFC0 000B 08 0000 0003 01 011100",
            "FFD8 FFC0 000B 08 0002 0000 01 011100",
            "FFD8 FFC0 0008 08 0002 0003 00",
            "FFD8 FFC0 0000 08 0002 0003 01 011100",
            "FFD8 FFE0 0001 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFE0 0100 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFD8 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFDA 0002 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FF01 0002 FFC0 000B 08 0002 0003 01 011100",
            "FFD8 FFC3 000B 08 0002 0003 01 011100"
    })
    void aDamagedHeaderIsNone(String hex) throws IOException {
        assertThat(read(hex)).isEmpty();
    }

    @Test
    void otherFilesAreNoJpeg() throws IOException {
        for (String start : new String[] {"<html><script>", "GIF89a", "\u0089PNG\r\n\u001a\n", "RIFF1234WEBPVP8 ", "%PDF-1.7"}) {
            assertThat(JpegHeader.read(new ByteArrayInputStream(start.getBytes(StandardCharsets.ISO_8859_1)))).isEmpty();
        }
    }

    /** Wherever a file is cut off, the answer is a size or nothing, never an error. */
    @Test
    void aFileCanEndAnywhere() throws IOException {
        byte[] picture = jpeg(320, 200);
        for (int length = 0; length < picture.length; length++) {
            Optional<JpegHeader> header = JpegHeader.read(new ByteArrayInputStream(Arrays.copyOf(picture, length)));
            assertThat(header.orElse(new JpegHeader(320, 200))).isEqualTo(new JpegHeader(320, 200));
        }
    }

    @Test
    void aFileThatCannotBeReadIsAnError() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("gone");
            }
        };

        assertThatThrownBy(() -> JpegHeader.read(broken)).isInstanceOf(IOException.class).hasMessage("gone");
    }

    private static Optional<JpegHeader> read(String hex) throws IOException {
        byte[] bytes = HexFormat.of().parseHex(hex.replace(" ", ""));
        return JpegHeader.read(new ByteArrayInputStream(bytes));
    }
}
