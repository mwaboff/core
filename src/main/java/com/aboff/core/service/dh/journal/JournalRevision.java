package com.aboff.core.service.dh.journal;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;

/**
 * Makes one short value of everything a viewer may see. It changes when something of that changes, and
 * only then: a change to something hidden leaves it as it was.
 * <p>
 * The records are taken apart field by field, so that a new field doesn't compile until it is decided
 * here whether it counts. Change times don't, because no player learns of them.
 * </p>
 */
final class JournalRevision {

    private static final int BYTES = 16;

    private final MessageDigest digest;

    private JournalRevision() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java has SHA-256", e);
        }
    }

    /**
     * Makes the revision of one page.
     *
     * @param page the page as the viewer sees it
     * @return 22 letters, digits, "-" and "_"
     */
    static String of(VisiblePage page) {
        JournalRevision revision = new JournalRevision();
        revision.add(page);
        return revision.finish();
    }

    private String finish() {
        byte[] hash = Arrays.copyOf(digest.digest(), BYTES);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }

    private void add(VisiblePage page) {
        switch (page) {
            case VisiblePage(var id, var kind, var title, var summary, var sessionNumber, var sessionDate,
                             var character, var audience, var parts) -> {
                add(id, kind, title, summary, sessionNumber, sessionDate, character != null, parts.size());
                add(audience);
                parts.forEach(this::add);
            }
        }
    }

    private void add(VisiblePart part) {
        switch (part) {
            case VisiblePart(var id, var heading, var text, var audience) -> {
                add(id, heading, text);
                add(audience);
            }
        }
    }

    private void add(JournalAudience audience) {
        add(audience.kind(), audience.userIds().stream().sorted().toList());
    }

    /** Puts the length before each value, so that the same letters in other fields give another result. */
    private void add(Object... values) {
        for (Object value : values) {
            byte[] bytes = String.valueOf(value).getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(value == null ? -1 : bytes.length).flip());
            digest.update(bytes);
        }
    }
}
