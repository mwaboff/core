package com.aboff.core.service.dh.journal;

import com.aboff.core.model.annotation.RandomIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The folder with the files of all pictures: {@code {id}.jpg} and {@code {id}-small.jpg}. The IDs come
 * from the database, never from a request.
 * <p>
 * The nightly backup of the server links every {@code *.jpg} whose name doesn't start with a dot. So a
 * file gets such a name only when it is complete, and is never written to again.
 * </p>
 */
@Component
@Slf4j
class PictureFolder {

    private static final Pattern FILE_NAME = Pattern.compile(
            "(\\.?)([%s]{%d})(?:-small)?\\.(?:jpg|tmp)".formatted(RandomIdGenerator.ALPHABET, RandomIdGenerator.LENGTH));

    private final Path folder;
    private final int maxDiskUse;

    /**
     * Uses a folder. It is made when it is needed for the first time.
     *
     * @param folder the path of the folder
     * @param maxDiskUse how full its disk may be, in percent
     */
    PictureFolder(@Value("${application.pictures.folder}") String folder,
                  @Value("${application.pictures.max-disk-use}") int maxDiskUse) {
        this.folder = Path.of(folder).toAbsolutePath().normalize();
        this.maxDiskUse = maxDiskUse;
    }

    /**
     * Says whether the disk is too full for another picture.
     *
     * @return true if more of it is in use than allowed
     */
    boolean isFull() {
        try {
            FileStore disk = Files.getFileStore(Files.createDirectories(folder));
            long used = disk.getTotalSpace() - disk.getUsableSpace();
            return used > disk.getTotalSpace() / 100 * maxDiskUse;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Stores the files of a new picture, both or none.
     *
     * @param id the ID of the picture
     * @param large the large file
     * @param small the small file
     */
    void write(String id, InputStreamSource large, InputStreamSource small) {
        try {
            Files.createDirectories(folder);
            write(id, false, large);
            write(id, true, small);
        } catch (IOException e) {
            delete(id);
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Finds a file of a picture.
     *
     * @param id the ID of the picture
     * @param isSmall whether the small one is wanted
     * @return the file, empty if it isn't there
     */
    Optional<Resource> find(String id, boolean isSmall) {
        Path file = file(id, isSmall);
        if (!Files.isRegularFile(file)) {
            log.error("The file {} is missing", file.getFileName());
            return Optional.empty();
        }
        return Optional.of(new FileSystemResource(file));
    }

    /**
     * Deletes the files of a picture, as far as there are any. One that can't be deleted now is left for
     * {@link #deleteStrays}.
     *
     * @param id the ID of the picture
     */
    void delete(String id) {
        for (boolean isSmall : new boolean[] {false, true}) {
            delete(file(id, isSmall));
            delete(unfinished(id, isSmall));
        }
    }

    /**
     * Deletes files that belong to no picture, and those that were never finished. Files that aren't
     * named like ours stay.
     *
     * @param ids the IDs of all pictures there are
     * @param before only files from before this time, since a newer one may belong to a picture that is
     *               being stored
     * @return the number of deleted files
     */
    int deleteStrays(Set<String> ids, Instant before) {
        if (!Files.isDirectory(folder)) {
            return 0;
        }
        int deleted = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                if (isStray(file, ids) && Files.getLastModifiedTime(file).toInstant().isBefore(before)) {
                    deleted += delete(file) ? 1 : 0;
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return deleted;
    }

    private void write(String id, boolean isSmall, InputStreamSource source) throws IOException {
        Path unfinished = unfinished(id, isSmall);
        try (InputStream in = source.getInputStream()) {
            Files.copy(in, unfinished);
        }
        Files.move(unfinished, file(id, isSmall), StandardCopyOption.ATOMIC_MOVE);
    }

    private boolean isStray(Path file, Set<String> ids) {
        Matcher name = FILE_NAME.matcher(file.getFileName().toString());
        return name.matches() && (!name.group(1).isEmpty() || !ids.contains(name.group(2)));
    }

    private boolean delete(Path file) {
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("Couldn't delete {}", file.getFileName(), e);
            return false;
        }
    }

    private Path file(String id, boolean isSmall) {
        return folder.resolve(id + (isSmall ? "-small" : "") + ".jpg");
    }

    private Path unfinished(String id, boolean isSmall) {
        return folder.resolve("." + id + (isSmall ? "-small" : "") + ".tmp");
    }
}
