package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.enums.JournalAudienceKind;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Who a page of the journal, or something on it, is for.
 *
 * @param kind game masters, everyone or some
 * @param userIds with {@code SOME} the players it is for, otherwise empty. In a player's journal only
 *                that player's own ID can be here
 */
record JournalAudience(JournalAudienceKind kind, Set<Long> userIds) {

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
                ? new JournalAudience(JournalAudienceKind.GM, Set.of())
                : new JournalAudience(JournalAudienceKind.SOME, new TreeSet<>(grantedTo));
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
}
