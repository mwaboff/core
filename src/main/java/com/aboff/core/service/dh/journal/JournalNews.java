package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.JournalSeen;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toMap;

/**
 * Finds what is new to a player: pages they never opened, and parts they were given after they last
 * opened the page. Nothing is new for longer than two weeks after it was given. A line of a session that
 * is for everyone is no news: they read it while it is written. So while the session runs, its page is no
 * news either if it has nothing but such lines.
 */
@Component
@RequiredArgsConstructor
class JournalNews {

    private static final Duration STAYS_NEW = Duration.ofDays(14);

    private static final Comparator<VisiblePart> FOR_SOME_THEN_LATEST = Comparator
            .comparing((VisiblePart part) -> part.audience().isForSome())
            .thenComparing(VisiblePart::givenAt);

    private final JournalSeenRepository seenRepository;
    private final Clock clock;

    /**
     * Something new.
     *
     * @param page the page that is new, or that the new part is on
     * @param part the latest new part, one for some players before all others; null if the player never opened
     *             the page
     * @param isForSome whether the page or something new on it is for some players only
     * @param givenAt when the player was given it, or the latest thing on a page they never opened
     */
    record Item(VisiblePage page, VisiblePart part, boolean isForSome, LocalDateTime givenAt) {
    }

    /**
     * Finds the news for a viewer. What only some players have comes first, so that it doesn't disappear
     * behind what everyone has got since.
     *
     * @param viewer whose journal it is
     * @param journal the journal of that viewer
     * @return the news, first what is for some players, then the latest, each page once at most; always
     *         empty for a game master
     */
    List<Item> of(JournalViewer viewer, VisibleJournal journal) {
        if (viewer.isGameMaster()) {
            return List.of();
        }
        Map<String, LocalDateTime> seenAt = seenRepository.findOfPlayer(viewer.campaignId(), viewer.userId()).stream()
                .collect(toMap(seen -> seen.getPage().getId(), JournalSeen::getSeenAt));
        LocalDateTime oldest = LocalDateTime.now(clock).minus(STAYS_NEW);
        return journal.pages().stream()
                .flatMap(page -> newOn(page, seenAt.get(page.id()), oldest).stream())
                .sorted(Comparator.comparing(Item::isForSome).thenComparing(Item::givenAt).reversed())
                .toList();
    }

    private Optional<Item> newOn(VisiblePage page, LocalDateTime seenAt, LocalDateTime oldest) {
        if (page.isRunning() && partsThatCount(page).findAny().isEmpty()) {
            return Optional.empty();
        }
        List<VisiblePart> newParts = partsThatCount(page)
                .filter(part -> !part.givenAt().isBefore(oldest))
                .filter(part -> seenAt == null || part.givenAt().isAfter(seenAt))
                .toList();
        boolean isForSome = page.isForSome(newParts.stream().map(VisiblePart::audience));
        if (seenAt == null) {
            return Stream.concat(Stream.of(page.givenAt()), newParts.stream().map(VisiblePart::givenAt))
                    .max(Comparator.naturalOrder())
                    .filter(givenAt -> !givenAt.isBefore(oldest))
                    .map(givenAt -> new Item(page, null, isForSome, givenAt));
        }
        return newParts.stream()
                .max(FOR_SOME_THEN_LATEST)
                .map(part -> new Item(page, part, isForSome, part.givenAt()));
    }

    private Stream<VisiblePart> partsThatCount(VisiblePage page) {
        return Stream.concat(
                page.parts().stream(),
                page.lines().stream().map(VisibleLine::part).filter(line -> line.audience().isForSome()));
    }
}
