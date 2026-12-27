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
 * is for everyone is no news: they read it while it is written.
 */
@Component
@RequiredArgsConstructor
class JournalNews {

    private static final Duration STAYS_NEW = Duration.ofDays(14);

    private final JournalSeenRepository seenRepository;
    private final Clock clock;

    /**
     * Something new.
     *
     * @param page the page that is new, or that the new part is on
     * @param part the latest new part, null if the player never opened the page
     * @param givenAt when the player was given it, or the latest thing on a page they never opened
     */
    record Item(VisiblePage page, VisiblePart part, LocalDateTime givenAt) {
    }

    /**
     * Finds the news for a viewer.
     *
     * @param viewer whose journal it is
     * @param journal the journal of that viewer
     * @return the news, the latest first, each page once at most; always empty for a game master
     */
    List<Item> of(JournalViewer viewer, VisibleJournal journal) {
        if (viewer.isGameMaster()) {
            return List.of();
        }
        Map<String, LocalDateTime> seenAt = seenRepository.findOfPlayer(viewer.campaignId(), viewer.userId()).stream()
                .collect(toMap(seen -> seen.getPage().getId(), JournalSeen::getSeenAt));
        LocalDateTime oldest = LocalDateTime.now(clock).minus(STAYS_NEW);
        return journal.pages().stream()
                .flatMap(page -> newOn(page, seenAt.get(page.id())).stream())
                .filter(item -> !item.givenAt().isBefore(oldest))
                .sorted(Comparator.comparing(Item::givenAt).reversed())
                .toList();
    }

    private Optional<Item> newOn(VisiblePage page, LocalDateTime seenAt) {
        if (seenAt == null) {
            return Stream.concat(Stream.of(page.givenAt()), partsThatCount(page).map(VisiblePart::givenAt))
                    .max(Comparator.naturalOrder())
                    .map(givenAt -> new Item(page, null, givenAt));
        }
        return partsThatCount(page)
                .filter(part -> part.givenAt().isAfter(seenAt))
                .max(Comparator.comparing(VisiblePart::givenAt))
                .map(part -> new Item(page, part, part.givenAt()));
    }

    private Stream<VisiblePart> partsThatCount(VisiblePage page) {
        return Stream.concat(
                page.parts().stream(),
                page.lines().stream().map(VisibleLine::part).filter(line -> line.audience().isForSome()));
    }
}
