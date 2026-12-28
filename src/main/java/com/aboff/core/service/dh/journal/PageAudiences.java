package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.enums.JournalItemType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Who a page and everything on it is for. Works out what a change means for the whole page; nothing
 * is stored here.
 *
 * @param page the page
 * @param audiences the audience of the page, then those of the things on it
 */
record PageAudiences(JournalItem page, Map<JournalItem, JournalAudience> audiences) {

    /**
     * Collects the audiences of a page.
     *
     * @param page the page as a game master sees it
     * @return its audiences
     */
    static PageAudiences of(VisiblePage page) {
        JournalItem pageItem = new JournalItem(JournalItemType.PAGE, page.id());
        Map<JournalItem, JournalAudience> audiences = new LinkedHashMap<>();
        audiences.put(pageItem, page.audience());
        page.texts().forEach(part -> audiences.put(new JournalItem(JournalItemType.PART, part.id()), part.audience()));
        page.pins().forEach(pin -> audiences.put(new JournalItem(JournalItemType.PIN, pin.id()), pin.audience()));
        return new PageAudiences(pageItem, Collections.unmodifiableMap(audiences));
    }

    /**
     * Finds the audience of the page or of something on it.
     *
     * @param item the page or the thing
     * @return its audience, null if it isn't here
     */
    JournalAudience audienceOf(JournalItem item) {
        return audiences.get(item);
    }

    /**
     * Changes some audiences and leaves all others as they are.
     *
     * @param changes things that are here, with their new audiences
     * @return the audiences after the change
     */
    PageAudiences with(Map<JournalItem, JournalAudience> changes) {
        return map((item, audience) -> changes.getOrDefault(item, audience));
    }

    /**
     * Gives the page to everybody one thing on it is for. Those who didn't have the page see that
     * thing and nothing else on it, and nothing changes for those who had it.
     *
     * @param opener the thing that opens the page, with its new audience
     * @return the audiences after the change
     */
    PageAudiences openedBy(JournalItem opener) {
        JournalAudience before = audienceOf(page);
        JournalAudience after = before.plus(audienceOf(opener));
        if (after.equals(before)) {
            return this;
        }
        return map((item, audience) -> {
            if (item.equals(page)) {
                return after;
            }
            return item.equals(opener) ? audience : audience.closedToNewcomers(before, after);
        });
    }

    /**
     * Compares with the same page at another time.
     *
     * @param other the same things with other audiences
     * @return true if there is a player who sees something here that they don't see there
     */
    boolean showsMoreThan(PageAudiences other) {
        return !shownMoreThanIn(other).isEmpty();
    }

    /**
     * Compares with the same page at another time.
     *
     * @param other the same things with other audiences
     * @return whatever a player sees here that they don't see there
     */
    List<JournalItem> shownMoreThanIn(PageAudiences other) {
        return audiences.keySet().stream()
                .filter(item -> !readersOf(item).isWithin(other.readersOf(item)))
                .toList();
    }

    /**
     * Describes how the audiences of the stored page differ from these.
     *
     * @param stored the page after the change, as a game master sees it. Things that weren't there
     *               before count as hidden before
     * @return the answer that also undoes the change
     */
    JournalAudienceChangeDto changeTo(VisiblePage stored) {
        return changeTo(stored, JournalRevision.stampsOn(stored).keySet());
    }

    /**
     * Says what a change did, for a request whose author gets no texts with the answer.
     *
     * @param stored the page after the change
     * @param asSeen the IDs of what was as the author saw it right before the change. Only this gets a stamp, or
     *               the next request would seem to have seen the rest too
     * @return the change
     */
    JournalAudienceChangeDto changeTo(VisiblePage stored, Set<String> asSeen) {
        PageAudiences after = of(stored);
        Map<String, String> stamps = JournalRevision.stampsOn(stored);
        stamps.keySet().retainAll(asSeen);
        List<JournalItem> changed = after.audiences.keySet().stream()
                .filter(item -> !after.audienceOf(item).equals(audienceBefore(item)))
                .toList();
        return new JournalAudienceChangeDto(
                changed.stream().map(item -> toDto(item, after.audienceOf(item), stamps.get(item.id()))).toList(),
                changed.stream().map(item -> toDto(item, audienceBefore(item), null)).toList(),
                JournalRevision.of(stored),
                JournalRevision.ofReaders(stored));
    }

    private JournalAudience audienceBefore(JournalItem item) {
        return audiences.getOrDefault(item, JournalAudience.GAME_MASTERS);
    }

    private static JournalAudienceChangeDto.Item toDto(JournalItem item, JournalAudience audience, String stamp) {
        return new JournalAudienceChangeDto.Item(item.type(), item.id(), audience.toDto(), stamp);
    }

    /** Who really sees something: they need the page as well. */
    private JournalAudience readersOf(JournalItem item) {
        return audienceOf(item).among(audienceOf(page));
    }

    private PageAudiences map(BiFunction<JournalItem, JournalAudience, JournalAudience> change) {
        Map<JournalItem, JournalAudience> changed = new LinkedHashMap<>(audiences);
        changed.replaceAll(change);
        return new PageAudiences(page, Collections.unmodifiableMap(changed));
    }
}
