package com.aboff.core.service.dh.journal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.InputStreamSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.aboff.core.service.dh.journal.TestPictures.filesIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PictureFolderTest {

    private static final String ID = "k3x9m2qp7d4w";
    private static final String OTHER = "p7c2urp7c2ur";
    private static final InputStreamSource LARGE = new ByteArrayResource(new byte[] {1, 2, 3});
    private static final InputStreamSource SMALL = new ByteArrayResource(new byte[] {4});
    private static final Instant NOW = Instant.parse("2026-12-27T03:30:00Z");

    @TempDir
    private Path parent;

    private Path path;
    private PictureFolder folder;

    @BeforeEach
    void setUp() {
        path = parent.resolve("data/pictures");
        folder = new PictureFolder(path.toString(), 100);
    }

    @Test
    void theFolderIsMadeForTheFirstPicture() throws IOException {
        folder.write(ID, LARGE, SMALL);

        assertThat(filesIn(path)).containsExactly(ID + "-small.jpg", ID + ".jpg");
        assertThat(folder.find(ID, false).orElseThrow().getContentAsByteArray()).containsExactly(1, 2, 3);
        assertThat(folder.find(ID, true).orElseThrow().getContentAsByteArray()).containsExactly(4);
    }

    @Test
    void aPictureThatBreaksOffLeavesNothing() {
        InputStreamSource broken = () -> new SequenceInputStream(new ByteArrayInputStream(new byte[] {1}), new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("gone");
            }
        });

        assertThatThrownBy(() -> folder.write(ID, broken, SMALL)).isInstanceOf(UncheckedIOException.class);
        assertThat(filesIn(path)).isEmpty();
        assertThatThrownBy(() -> folder.write(ID, LARGE, broken)).isInstanceOf(UncheckedIOException.class);
        assertThat(filesIn(path)).isEmpty();
    }

    /** The backup takes every *.jpg without a dot in front, so it must not find half a picture. */
    @Test
    void aFileThatIsNotCompleteHasAnotherName() {
        List<String> whileWriting = new ArrayList<>();
        InputStreamSource watched = () -> new ByteArrayInputStream(new byte[] {1}) {
            @Override
            public void close() {
                whileWriting.addAll(filesIn(path));
            }
        };

        folder.write(ID, watched, SMALL);

        assertThat(whileWriting).containsExactly("." + ID + ".tmp");
    }

    @Test
    void aMissingFileIsNotFound() {
        assertThat(folder.find(ID, false)).isEmpty();
    }

    @Test
    void deletingTakesBothFilesAndNoOthers() {
        folder.write(ID, LARGE, SMALL);
        folder.write(OTHER, LARGE, SMALL);

        folder.delete(ID);
        folder.delete(ID);

        assertThat(filesIn(path)).containsExactly(OTHER + "-small.jpg", OTHER + ".jpg");
    }

    @Test
    void theDiskIsFullAboveTheLimit() {
        assertThat(folder.isFull()).isFalse();
        assertThat(new PictureFolder(path.toString(), 0).isFull()).isTrue();
    }

    @Test
    void oldFilesWithoutAPictureAreDeleted() throws IOException {
        for (String name : new String[] {ID + ".jpg", ID + "-small.jpg", OTHER + ".jpg", OTHER + "-small.jpg",
                "." + ID + ".tmp", "." + OTHER + "-small.tmp", "notes.txt", "holiday.jpg", ".gitkeep"}) {
            file(name, NOW.minusSeconds(1));
        }
        file("n2w2n2w2n2w2.jpg", NOW);

        assertThat(folder.deleteStrays(Set.of(ID), NOW)).isEqualTo(4);

        assertThat(filesIn(path)).containsExactlyInAnyOrder(ID + ".jpg", ID + "-small.jpg", "n2w2n2w2n2w2.jpg",
                "notes.txt", "holiday.jpg", ".gitkeep");
    }

    @Test
    void withoutAFolderThereAreNoOldFiles() {
        assertThat(folder.deleteStrays(Set.of(), NOW)).isZero();
        assertThat(path).doesNotExist();
    }

    private void file(String name, Instant modifiedAt) throws IOException {
        Files.createDirectories(path);
        Files.setLastModifiedTime(Files.createFile(path.resolve(name)), FileTime.from(modifiedAt));
    }
}
