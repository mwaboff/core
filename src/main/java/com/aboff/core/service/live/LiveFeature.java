package com.aboff.core.service.live;

import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.core.Authentication;

/**
 * A part of the application that pages can listen to. Every Spring bean of this type is found by itself.
 * It says that something changed with {@link LiveConnections#look}, never to whom that matters.
 */
public interface LiveFeature {

    /**
     * Returns the first half of its topics.
     *
     * @return a letter, then letters, digits and hyphens; unlike that of any other feature
     */
    String name();

    /**
     * Reads what a user may know now, in a transaction of its own. This runs for everyone who listens
     * after each change, and only a few at once for all features together, so a slow one holds up the
     * others. It should take few queries. Nothing can be loaded lazily afterwards.
     *
     * @param id the ID in the topic
     * @param auth the user
     * @return what they may know
     * @throws EntityNotFoundException if they have no access, or there is no such thing
     */
    LiveView look(Long id, Authentication auth);
}
