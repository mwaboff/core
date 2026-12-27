package com.aboff.core.service.dh.journal;

import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * For methods that read the journal and change nothing. {@link JournalVisibility} puts a journal together
 * from several queries. Here they all read at one point in time, so that a page from before a change never
 * meets a part from after it.
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
@interface ReadsJournal {
}
