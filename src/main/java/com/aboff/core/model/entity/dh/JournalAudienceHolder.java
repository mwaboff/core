package com.aboff.core.model.entity.dh;

import com.aboff.core.model.enums.JournalAudienceKind;

import java.time.LocalDateTime;

/**
 * Something in the journal that has an audience of its own. With {@code SOME} it is for the players who
 * have a {@link JournalGrant} on it.
 */
public interface JournalAudienceHolder {

    String getId();

    JournalAudienceKind getAudience();

    void setAudience(JournalAudienceKind audience);

    /**
     * Returns when the audience last changed.
     *
     * @return the time in UTC
     */
    LocalDateTime getAudienceAt();

    void setAudienceAt(LocalDateTime audienceAt);
}
