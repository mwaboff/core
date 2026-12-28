package com.aboff.core.service.dh.journal;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/**
 * What the beginning of a JPEG says about it. The picture itself is never opened: a small file can hold
 * more pixels than the server has memory for.
 *
 * @param width the width in pixels, at least 1
 * @param height the height in pixels, at least 1
 */
record JpegHeader(int width, int height) {

    private static final int START_OF_PICTURE = 0xFFD8;
    private static final int MARKER = 0xFF;
    private static final int BITS_PER_COLOR = 8;

    /**
     * Reads as far as the size of the picture, which stands before the picture itself.
     *
     * @param file the file; isn't closed
     * @return the header, empty if the file isn't a JPEG that browsers show or its header is damaged
     * @throws IOException if the file can't be read
     */
    static Optional<JpegHeader> read(InputStream file) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(file));
        try {
            return in.readUnsignedShort() == START_OF_PICTURE ? readSegments(in) : Optional.empty();
        } catch (EOFException _) {
            return Optional.empty();
        }
    }

    /** A segment is a marker of two bytes, a length that counts itself, and that much less two of data. */
    private static Optional<JpegHeader> readSegments(DataInputStream in) throws IOException {
        while (in.readUnsignedByte() == MARKER) {
            int kind = in.readUnsignedByte();
            while (kind == MARKER) {
                kind = in.readUnsignedByte();
            }
            if (!hasLength(kind)) {
                return Optional.empty();
            }
            int length = in.readUnsignedShort() - 2;
            if (length < 0) {
                return Optional.empty();
            }
            if (isStartOfFrame(kind)) {
                return readSize(in, length);
            }
            in.skipNBytes(length);
        }
        return Optional.empty();
    }

    private static Optional<JpegHeader> readSize(DataInputStream in, int length) throws IOException {
        if (in.readUnsignedByte() != BITS_PER_COLOR) {
            return Optional.empty();
        }
        int height = in.readUnsignedShort();
        int width = in.readUnsignedShort();
        int colors = in.readUnsignedByte();
        boolean isValid = width > 0 && height > 0 && colors > 0 && length == 6 + 3 * colors;
        return isValid ? Optional.of(new JpegHeader(width, height)) : Optional.empty();
    }

    /** Markers without one, and the start and end of the picture data, don't belong before the size. */
    private static boolean hasLength(int kind) {
        return kind >= 0xC0 && !(kind >= 0xD0 && kind <= 0xDA);
    }

    /** The three kinds of JPEG that browsers show: baseline, extended and progressive. */
    private static boolean isStartOfFrame(int kind) {
        return kind >= 0xC0 && kind <= 0xC2;
    }
}
