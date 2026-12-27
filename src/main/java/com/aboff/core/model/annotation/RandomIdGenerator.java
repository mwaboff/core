package com.aboff.core.model.annotation;

import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;

import java.security.SecureRandom;
import java.util.EnumSet;

/**
 * Makes the ids of {@link RandomId}: short enough to stand in a text, and without characters that
 * are easily mistaken for one another.
 */
public class RandomIdGenerator implements BeforeExecutionGenerator {

    /** The characters an id is made of. */
    public static final String ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789";

    /** How many characters an id has. */
    public static final int LENGTH = 12;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Makes an id for an entity that is about to be inserted.
     *
     * @param session      the session that inserts it
     * @param owner        the entity
     * @param currentValue the id it has, which is replaced
     * @param eventType    always an insert
     * @return a random id
     */
    @Override
    public Object generate(SharedSessionContractImplementor session, Object owner, Object currentValue,
                           EventType eventType) {
        StringBuilder id = new StringBuilder(LENGTH);
        for (int i = 0; i < LENGTH; i++) {
            id.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return id.toString();
    }

    /**
     * Says when a value is made.
     *
     * @return on insert only
     */
    @Override
    public EnumSet<EventType> getEventTypes() {
        return EventTypeSets.INSERT_ONLY;
    }
}
