package com.aboff.core.model.enums;

/**
 * What a page of a campaign's journal is about.
 * <p>
 * Any change here must be mirrored in the {@code check_journal_page_kind} constraint on the
 * {@code journal_pages} table.
 * </p>
 */
public enum JournalPageKind {

    /** One evening of play, with a number and a date. */
    SESSION,

    /** Somebody the party may meet. Can belong to an NPC of the campaign. */
    PERSON,

    /** A place. */
    PLACE,

    /** Something the party has to do. */
    QUEST,

    /** Something that happened before the story began. */
    HISTORY,

    /** A player character of the campaign. */
    CHARACTER,

    /** What the campaign is about: its world, tone and rules. */
    FRAME,

    /** Anything else. */
    OTHER,

    /** A map. */
    MAP,

    /** A picture. */
    PICTURE
}
