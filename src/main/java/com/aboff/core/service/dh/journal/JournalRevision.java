package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.JournalAudienceKind;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Makes one short value of everything a viewer may see. It changes when something of that changes, and
 * only then: a change to something hidden leaves it as it was.
 * <p>
 * The records are taken apart field by field, so that a new field doesn't compile until it is decided
 * here whether it counts. Times and the version of a page don't: they can change while everything the
 * viewer sees stays the same. What runs out by the clock doesn't either, or there would be a new value
 * although nobody did anything: whether a line is live, and lines without text, which players see only
 * while they are live.
 * </p>
 * <p>
 * Whatever counts has to be announced when it changes, by an event {@link JournalLive} listens to, or be left
 * out in {@link VisibleJournal#withoutUnannounced}. Otherwise the next hidden change gives itself away.
 * </p>
 */
final class JournalRevision {

    /** The readers of what no player reads. So whoever makes something hidden knows them beforehand. */
    static final String ONLY_GAME_MASTERS = "GM";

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
     * Makes the revision of a player's journal.
     *
     * @param campaignName the name of the campaign
     * @param journal the journal as the viewer sees it
     * @return 22 letters, digits, "-" and "_"
     */
    static String of(String campaignName, VisibleJournal journal) {
        JournalRevision revision = new JournalRevision();
        revision.add(campaignName);
        revision.add(journal);
        return revision.finish();
    }

    /**
     * Makes the revision of a game master's journal. It also covers whether the campaign has ended
     * and who its players are, which only game masters read in the journal.
     *
     * @param campaign the campaign
     * @param journal the journal as the game master sees it
     * @param players everyone a page can be for by name
     * @return 22 letters, digits, "-" and "_"
     */
    static String forGameMaster(Campaign campaign, VisibleJournal journal, List<GmJournalResponse.Player> players) {
        JournalRevision revision = new JournalRevision();
        revision.add(campaign.getName(), campaign.isEnded(), players.size());
        players.forEach(revision::add);
        revision.add(journal);
        return revision.finish();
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

    /**
     * Makes a value of who really reads a page and each of its parts now, not of whom they are meant
     * for. What nobody reads doesn't count, and neither does the order of the parts. Lines and pins have
     * a value of their own.
     *
     * @param page the page as a game master sees it
     * @return 22 letters, digits, "-" and "_", or {@link #ONLY_GAME_MASTERS}
     */
    static String ofReaders(VisiblePage page) {
        JournalAudience ofPage = page.readersOf(page.audience());
        if (isHidden(ofPage)) {
            return ONLY_GAME_MASTERS;
        }
        JournalRevision revision = new JournalRevision();
        revision.add(ofPage);
        page.parts().stream().sorted(Comparator.comparing(VisiblePart::id)).forEach(part -> {
            JournalAudience readers = page.readersOf(part.audience());
            if (!isHidden(readers)) {
                revision.add(part.id());
                revision.add(readers);
            }
        });
        return revision.finish();
    }

    /**
     * Makes a value of who really reads one line or pin now.
     *
     * @param page the page it is on, as a game master sees it
     * @param audience who the line or pin is for
     * @return 22 letters, digits, "-" and "_", or {@link #ONLY_GAME_MASTERS}
     */
    static String ofReaders(VisiblePage page, JournalAudience audience) {
        JournalAudience readers = page.readersOf(audience);
        if (isHidden(readers)) {
            return ONLY_GAME_MASTERS;
        }
        JournalRevision revision = new JournalRevision();
        revision.add(readers);
        return revision.finish();
    }

    /**
     * Stamps a page and everything on it. The stamps come back when something is given to players, and
     * {@link JournalAudienceService#give} compares them. Only answers for game masters have them, because
     * a stamp says something about its text. It says what a thing is like, not how often it has changed: once it
     * is as before, it has the stamp of before.
     *
     * @param page the page as a game master sees it
     * @return the stamps by the IDs of the page, its parts, lines and pins
     */
    static Map<String, String> stampsOn(VisiblePage page) {
        Map<String, String> stamps = new HashMap<>();
        stamps.put(page.id(), stampOf(page));
        page.texts().forEach(text -> stamps.put(text.id(), stampOf(text, page)));
        page.pins().forEach(pin -> stamps.put(pin.id(), stampOf(pin, page)));
        return stamps;
    }

    /**
     * Stamps the title, the summary and the picture of a page, who it is for and who reads it now. What is on
     * the page has stamps of its own.
     *
     * @param page the page as a game master sees it
     * @return 22 letters, digits, "-" and "_"
     */
    static String stampOf(VisiblePage page) {
        JournalRevision revision = new JournalRevision();
        switch (page) {
            case VisiblePage(var id, var _, var title, var summary, var picture, var _, var _, var _, var _, var _,
                             var audience, var _, var _, var _, var _, var _, var _, var _) -> {
                revision.add(id, title, summary, picture == null ? null : picture.id());
                revision.add(audience);
                revision.add(page.readersOf(audience));
            }
        }
        return revision.finish();
    }

    /**
     * Stamps a part, or the text of a line, who it is for and who of them is a player now. Who has its page
     * doesn't count: giving the page leaves the stamps of what is on it.
     *
     * @param text the part as a game master sees it
     * @param page the page it is on
     * @return 22 letters, digits, "-" and "_"
     */
    static String stampOf(VisiblePart text, VisiblePage page) {
        JournalRevision revision = new JournalRevision();
        revision.add(text);
        revision.add(text.audience().amongPlayers(page.playerIds()));
        return revision.finish();
    }

    /**
     * Stamps a pin with its place, who it is for and who of them is a player now.
     *
     * @param pin the pin as a game master sees it
     * @param map the map it is on
     * @return 22 letters, digits, "-" and "_"
     */
    static String stampOf(VisiblePin pin, VisiblePage map) {
        JournalRevision revision = new JournalRevision();
        revision.add(pin);
        revision.add(pin.audience().amongPlayers(map.playerIds()));
        return revision.finish();
    }

    private static boolean isHidden(JournalAudience audience) {
        return audience.kind() == JournalAudienceKind.GM;
    }

    private String finish() {
        byte[] hash = Arrays.copyOf(digest.digest(), BYTES);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
    }

    private void add(VisibleJournal journal) {
        switch (journal) {
            // The pictures follow from the pages and their texts.
            case VisibleJournal(var pages, var _, var characters, var npcs, var table, var fear) -> {
                add(pages.size(), characters.size(), npcs.size());
                pages.forEach(this::add);
                characters.forEach(this::add);
                npcs.forEach(this::add);
                add(table);
                add(fear);
            }
        }
    }

    private void add(VisiblePage page) {
        switch (page) {
            // What was shown changes only together with the table, which counts. The players
            // are counted once for the whole journal.
            case VisiblePage(var id, var kind, var title, var summary, var picture, var sessionNumber, var sessionDate,
                             var isRunning, var character, var npc, var audience, var _, var _, var parts,
                             var lines, var pins, var _, var _) -> {
                List<VisibleLine> linesWithText = lines.stream().filter(line -> !line.isBlank()).toList();
                add(id, kind, title, summary, sessionNumber, sessionDate, isRunning, character != null, npc != null,
                        parts.size(), linesWithText.size(), pins.size());
                add(picture);
                if (npc != null) {
                    add(npc);
                }
                add(audience);
                parts.forEach(this::add);
                linesWithText.forEach(this::add);
                pins.forEach(this::add);
            }
        }
    }

    private void add(JournalPictureResponse picture) {
        switch (picture) {
            case null -> add((Object) null);
            case JournalPictureResponse(var id, var title, var width, var height) -> add(id, title, width, height);
        }
    }

    private void add(VisibleLine line) {
        switch (line) {
            case VisibleLine(var part, var _, var _, var _) -> add(part);
        }
    }

    /** The time counts here: showing the same page once more is something to notice. */
    private void add(VisibleTable table) {
        switch (table) {
            case null -> add((Object) null);
            case VisibleTable(var pageId, var since) -> add(pageId, since);
        }
    }

    private void add(VisibleFear fear) {
        switch (fear) {
            case null -> add((Object) null);
            case VisibleFear(var value, var isShared) -> add(value, isShared);
        }
    }

    private void add(VisiblePart part) {
        switch (part) {
            case VisiblePart(var id, var heading, var text, var audience, var _) -> {
                add(id, heading, text);
                add(audience);
            }
        }
    }

    private void add(VisiblePin pin) {
        switch (pin) {
            case VisiblePin(var id, var x, var y, var label, var sign, var linkPageId, var audience) -> {
                add(id, x, y, label, sign, linkPageId);
                add(audience);
            }
        }
    }

    private void add(JournalAudience audience) {
        add(audience.kind(), audience.userIds().stream().sorted().toList());
    }

    private void add(JournalCharacterResponse character) {
        switch (character) {
            case JournalCharacterResponse(var sheetId, var name, var ancestry, var community, var className,
                                          var level, var pageId) ->
                    add(sheetId, name, ancestry, community, className, level, pageId);
        }
    }

    private void add(JournalNpcResponse npc) {
        switch (npc) {
            case JournalNpcResponse(var sheetId, var name) -> add(sheetId, name);
        }
    }

    private void add(GmJournalResponse.Player player) {
        switch (player) {
            case GmJournalResponse.Player(var userId, var name, var characterNames) -> {
                add(userId, name, characterNames.size());
                characterNames.forEach(this::add);
            }
        }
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
