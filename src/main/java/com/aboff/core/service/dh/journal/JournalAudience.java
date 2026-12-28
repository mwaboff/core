package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.enums.JournalAudienceKind;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

import static java.util.stream.Collectors.toSet;

/**
 * Who a page of the journal, or something on it, is for.
 *
 * @param kind game masters, everyone or some
 * @param userIds with {@code SOME} the players it is for, otherwise empty. In a player's journal only
 *                that player's own ID can be here
 */
record JournalAudience(JournalAudienceKind kind, Set<Long> userIds) {

    static final JournalAudience GAME_MASTERS = new JournalAudience(JournalAudienceKind.GM, Set.of());
    static final JournalAudience EVERYONE = new JournalAudience(JournalAudienceKind.ALL, Set.of());

    /**
     * Makes an audience from what is stored. {@code SOME} without a single player is for nobody, so
     * it becomes {@code GM}.
     *
     * @param kind the stored audience
     * @param grantedTo the players with a grant, which count with {@code SOME} only
     * @return the audience
     */
    static JournalAudience of(JournalAudienceKind kind, Set<Long> grantedTo) {
        if (kind != JournalAudienceKind.SOME) {
            return new JournalAudience(kind, Set.of());
        }
        return grantedTo.isEmpty()
                ? GAME_MASTERS
                : new JournalAudience(JournalAudienceKind.SOME, new TreeSet<>(grantedTo));
    }

    /**
     * Makes an audience from what is stored.
     *
     * @param kind the stored audience
     * @param grants the grants on the same thing
     * @return the audience
     */
    static JournalAudience ofGrants(JournalAudienceKind kind, Collection<JournalGrant> grants) {
        Set<Long> grantedTo = grants.stream().map(grant -> grant.getUser().getId()).collect(toSet());
        return of(kind, grantedTo);
    }

    /**
     * Says whether it is for a player.
     *
     * @param userId the ID of the player
     * @return true if it is for everyone or for them by name
     */
    boolean includes(Long userId) {
        return isForEveryone() || userIds.contains(userId);
    }

    /**
     * Says whether it is for every player.
     *
     * @return true if it is
     */
    boolean isForEveryone() {
        return kind == JournalAudienceKind.ALL;
    }

    /**
     * Says whether it is for some of the players by name.
     *
     * @return true if it is
     */
    boolean isForSome() {
        return kind == JournalAudienceKind.SOME;
    }

    /**
     * Makes the form game masters read.
     *
     * @return the audience, with IDs only if it names somebody
     */
    JournalAudienceDto toDto() {
        return new JournalAudienceDto(kind, isForSome() ? List.copyOf(userIds) : null);
    }

    /**
     * Joins two audiences.
     *
     * @param other the other audience
     * @return who is in at least one of them
     */
    JournalAudience plus(JournalAudience other) {
        if (isForEveryone() || other.isForEveryone()) {
            return EVERYONE;
        }
        Set<Long> both = new HashSet<>(userIds);
        both.addAll(other.userIds);
        return of(JournalAudienceKind.SOME, both);
    }

    /**
     * Finds out who sees something on a page: whoever it is for and has the page as well.
     *
     * @param page the audience of the page
     * @return who is in both audiences
     */
    JournalAudience among(JournalAudience page) {
        if (page.isForEveryone()) {
            return this;
        }
        return isForEveryone() ? page : only(page::includes);
    }

    /**
     * Leaves out whoever is named but isn't one of these players.
     *
     * @param playerIds the IDs of players
     * @return the audience, the same if it names nobody
     */
    JournalAudience amongPlayers(Set<Long> playerIds) {
        return only(playerIds::contains);
    }

    /**
     * Keeps something on a page from those who are about to get the page. A player it names stays
     * named, unless they are one of them.
     *
     * @param before the audience of the page so far
     * @param after the wider audience the page is about to have
     * @return an audience that shows the thing to the same players as before
     */
    JournalAudience closedToNewcomers(JournalAudience before, JournalAudience after) {
        return isForEveryone()
                ? before
                : only(userId -> before.includes(userId) || !after.includes(userId));
    }

    /**
     * Says whether nobody is in this audience who isn't in the other one.
     *
     * @param other the other audience
     * @return true if the other one is as wide or wider
     */
    boolean isWithin(JournalAudience other) {
        return other.isForEveryone() || !isForEveryone() && other.userIds.containsAll(userIds);
    }

    /** Leaves some of the players who are named. */
    private JournalAudience only(Predicate<Long> isKept) {
        return of(kind, userIds.stream().filter(isKept).collect(toSet()));
    }
}
