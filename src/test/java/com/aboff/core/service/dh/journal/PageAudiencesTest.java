package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.model.enums.JournalPageKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a change of audience means for the whole page.
 * <p>
 * Audiences are written as {@code GM}, {@code ALL} or the first letters of the players they name:
 * {@code SK} is for Sam and Kim. There is a third player, Tom.
 * </p>
 */
class PageAudiencesTest {

    private static final Map<Character, Long> PLAYERS = Map.of('S', 7L, 'K', 8L, 'T', 9L);
    private static final List<String> EVERY_AUDIENCE = List.of("GM", "ALL", "S", "K", "T", "SK", "ST", "KT", "SKT");

    private static final JournalItem PAGE = new JournalItem(JournalItemType.PAGE, "page");
    private static final JournalItem OPENER = new JournalItem(JournalItemType.PART, "opener");
    private static final JournalItem OTHER = new JournalItem(JournalItemType.PART, "other");

    // ==================== Opening the page with one of its parts ====================

    /**
     * Page before, new audience of the part that opens it, another part before; then the page and the
     * other part after.
     */
    @ParameterizedTest(name = "page {0}, opened for {1}, other part {2}: page {3}, other part {4}")
    @CsvSource({
            // Nobody has the page
            "GM,  ALL, ALL, ALL, GM",
            "GM,  ALL, GM,  ALL, GM",
            "GM,  ALL, S,   ALL, GM",
            "GM,  S,   ALL, S,   GM",
            "GM,  S,   S,   S,   GM",
            "GM,  S,   K,   S,   K",
            "GM,  S,   SK,  S,   K",
            // Sam has it, everyone gets it
            "S,   ALL, ALL, ALL, S",
            "S,   ALL, GM,  ALL, GM",
            "S,   ALL, S,   ALL, S",
            "S,   ALL, K,   ALL, GM",
            "S,   ALL, SK,  ALL, S",
            // Sam has it, Kim gets it
            "S,   K,   ALL, SK,  S",
            "S,   SK,  ALL, SK,  S",
            "S,   K,   GM,  SK,  GM",
            "S,   K,   S,   SK,  S",
            "S,   K,   K,   SK,  GM",
            "S,   K,   SK,  SK,  S",
            "S,   K,   T,   SK,  T",
            "S,   K,   SKT, SK,  ST",
            // Whoever it is for has the page already
            "S,   S,   ALL, S,   ALL",
            "SK,  S,   ALL, SK,  ALL",
            "S,   S,   K,   S,   K",
            "ALL, ALL, ALL, ALL, ALL",
            "ALL, S,   ALL, ALL, ALL",
            // It is for nobody
            "GM,  GM,  ALL, GM,  ALL",
            "S,   GM,  ALL, S,   ALL",
    })
    void openingAPage(String page, String opener, String other, String pageAfter, String otherAfter) {
        PageAudiences after = audiences(page, opener, other).openedBy(OPENER);

        assertThat(after).isEqualTo(audiences(pageAfter, opener, otherAfter));
    }

    @Test
    void openingAPageShowsNobodyAnythingElseAndTakesNothingAway() {
        for (String page : EVERY_AUDIENCE) {
            for (String opener : EVERY_AUDIENCE) {
                for (String other : EVERY_AUDIENCE) {
                    PageAudiences before = audiences(page, opener, other);
                    PageAudiences after = before.openedBy(OPENER);
                    for (Long player : PLAYERS.values()) {
                        assertThat(sees(player, after, OTHER))
                                .as("player %s and the other part of %s", player, before)
                                .isEqualTo(sees(player, before, OTHER));
                        assertThat(sees(player, after, OPENER))
                                .as("player %s and the opener of %s", player, before)
                                .isEqualTo(before.audienceOf(OPENER).includes(player));
                        assertThat(sees(player, after, PAGE))
                                .as("player %s and the page of %s", player, before)
                                .isEqualTo(sees(player, before, PAGE) || before.audienceOf(OPENER).includes(player));
                    }
                }
            }
        }
    }

    @Test
    void aPinOpensItsMapWithoutTheOtherPins() {
        JournalItem opener = new JournalItem(JournalItemType.PIN, "opener");
        JournalItem other = new JournalItem(JournalItemType.PIN, "other");
        PageAudiences before = PageAudiences.of(new VisiblePage(PAGE.id(), JournalPageKind.MAP, "Map", null, null, null, null,
                false, null, null, audience("S"), null, null, List.of(), List.of(), List.of(
                        JournalExamples.pin("opener", null, audience("K")),
                        JournalExamples.pin("other", null, audience("ALL"))), List.of(), Set.of()));

        assertThat(before.openedBy(opener).audiences())
                .isEqualTo(Map.of(PAGE, audience("SK"), opener, audience("K"), other, audience("S")));
    }

    // ==================== Does a player see more? ====================

    @ParameterizedTest(name = "page {0} part {1}, then page {2} part {3}: {4}")
    @CsvSource({
            "ALL, GM,  ALL, ALL, true",
            "ALL, GM,  ALL, S,   true",
            "ALL, S,   ALL, K,   true",
            "ALL, SKT, ALL, ALL, true",
            "S,   ALL, SK,  ALL, true",
            "GM,  GM,  S,   GM,  true",
            "ALL, ALL, ALL, ALL, false",
            "ALL, ALL, ALL, SKT, false",
            "ALL, SK,  ALL, S,   false",
            "ALL, ALL, GM,  ALL, false",
            // The part's own audience grows, but whoever that adds doesn't have the page
            "GM,  GM,  GM,  ALL, false",
            "ALL, S,   S,   ALL, false",
            "S,   S,   S,   SK,  false",
    })
    void seeingMoreThanBefore(String page, String part, String pageAfter, String partAfter, boolean isMore) {
        assertThat(audiences(pageAfter, "GM", partAfter).showsMoreThan(audiences(page, "GM", part)))
                .isEqualTo(isMore);
    }

    // ==================== The answer ====================

    @Test
    void aChangeListsExactlyWhatChanged() {
        VisiblePage stored = page("SK", "K", "S");

        JournalAudienceChangeDto change = audiences("S", "K", "ALL").changeTo(stored);

        Map<String, String> stamps = JournalRevision.stampsOn(stored);
        assertThat(change.now()).containsExactly(
                dto(PAGE, "SK", stamps.get(PAGE.id())), dto(OTHER, "S", stamps.get(OTHER.id())));
        assertThat(change.before()).containsExactly(dto(PAGE, "S"), dto(OTHER, "ALL"));
        assertThat(change.state()).isEqualTo(JournalRevision.of(stored));
    }

    @Test
    void onlyWhatItsAuthorSawHasAStamp() {
        VisiblePage stored = page("SK", "K", "S");

        JournalAudienceChangeDto change = audiences("S", "K", "ALL").changeTo(stored, Set.of(PAGE.id(), OPENER.id()));

        assertThat(change.now()).containsExactly(
                dto(PAGE, "SK", JournalRevision.stampOf(stored)), dto(OTHER, "S"));
    }

    @Test
    void somethingNewWasHiddenBefore() {
        PageAudiences before = new PageAudiences(PAGE, Map.of(PAGE, audience("ALL"), OPENER, audience("ALL")));

        VisiblePage stored = page("ALL", "ALL", "ALL");
        JournalAudienceChangeDto change = before.changeTo(stored);

        assertThat(change.now()).containsExactly(dto(OTHER, "ALL", JournalRevision.stampsOn(stored).get(OTHER.id())));
        assertThat(change.before()).containsExactly(dto(OTHER, "GM"));
    }

    @Test
    void aChangeOfNothingHasEmptyLists() {
        JournalAudienceChangeDto change = audiences("S", "K", "ALL").changeTo(page("S", "K", "ALL"));

        assertThat(change.now()).isEmpty();
        assertThat(change.before()).isEmpty();
        assertThat(change.state()).isNotEmpty();
    }

    private static boolean sees(Long player, PageAudiences audiences, JournalItem item) {
        return audiences.audienceOf(PAGE).includes(player) && audiences.audienceOf(item).includes(player);
    }

    private static PageAudiences audiences(String page, String opener, String other) {
        return PageAudiences.of(page(page, opener, other));
    }

    private static VisiblePage page(String page, String opener, String other) {
        return new VisiblePage(PAGE.id(), JournalPageKind.OTHER, "Harbor", null, null, null, null, false, null, null,
                audience(page), null, null,
                List.of(new VisiblePart(OPENER.id(), null, "", audience(opener), null)),
                List.of(new VisibleLine(new VisiblePart(OTHER.id(), null, "", audience(other), null), null, false, 0)),
                List.of(), List.of(), Set.of());
    }

    private static JournalAudienceChangeDto.Item dto(JournalItem item, String audience) {
        return dto(item, audience, null);
    }

    private static JournalAudienceChangeDto.Item dto(JournalItem item, String audience, String stamp) {
        return new JournalAudienceChangeDto.Item(item.type(), item.id(), audience(audience).toDto(), stamp);
    }

    private static JournalAudience audience(String written) {
        return switch (written) {
            case "GM", "ALL" -> JournalAudience.of(JournalAudienceKind.valueOf(written), Set.of());
            default -> JournalAudience.of(JournalAudienceKind.SOME,
                    written.chars().mapToObj(letter -> PLAYERS.get((char) letter)).collect(toSet()));
        };
    }
}
