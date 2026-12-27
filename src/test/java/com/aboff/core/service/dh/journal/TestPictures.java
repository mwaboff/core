package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalPicture;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Makes JPEGs for tests, and looks into the folder the tests keep them in.
 */
public final class TestPictures {

    static final Path FOLDER = Path.of("target/test-pictures");

    private TestPictures() {
        // Utility class — prevent instantiation.
    }

    static byte[] jpeg(int width, int height) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    /** A JPEG with these words after the picture, where no browser looks. */
    static byte[] jpegSaying(String words) {
        byte[] picture = jpeg(8, 8);
        byte[] text = words.getBytes(StandardCharsets.UTF_8);
        byte[] result = Arrays.copyOf(picture, picture.length + text.length);
        System.arraycopy(text, 0, result, picture.length, text.length);
        return result;
    }

    /** A valid JPEG that is exactly this long. */
    public static byte[] jpegOfSize(int bytes) {
        return Arrays.copyOf(jpeg(8, 8), bytes);
    }

    static MockMultipartFile large(byte[] bytes) {
        return new MockMultipartFile("large", "../../secret name.jpg", "image/jpeg", bytes);
    }

    static MockMultipartFile small(byte[] bytes) {
        return new MockMultipartFile("small", "x", "image/jpeg", bytes);
    }

    static void store(PictureFolder folder, JournalPicture picture, String words) {
        folder.write(picture.getId(), new ByteArrayResource(jpegSaying(words)),
                new ByteArrayResource(jpegSaying(words + " small")));
    }

    static List<String> filesOf(String pictureId) {
        return filesIn(FOLDER).stream().filter(name -> name.contains(pictureId)).toList();
    }

    static List<String> filesIn(Path folder) {
        if (!Files.exists(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
