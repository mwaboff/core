package com.aboff.core.model.annotation;

import org.hibernate.annotations.IdGeneratorType;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gives a new entity a random id, see {@link RandomIdGenerator}. For a {@code String} id of an
 * entity whose ids must not say how many others there are, or in which order they were made.
 */
@IdGeneratorType(RandomIdGenerator.class)
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RandomId {
}
