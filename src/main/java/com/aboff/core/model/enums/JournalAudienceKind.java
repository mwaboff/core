package com.aboff.core.model.enums;

/**
 * Who a page of a campaign's journal, or something on it, is for.
 * <p>
 * Any change here must be mirrored in the {@code check_journal_page_audience},
 * {@code check_journal_part_audience} and {@code check_journal_pin_audience} constraints.
 * </p>
 */
public enum JournalAudienceKind {

    /** Only those who run the campaign. */
    GM,

    /** Every player. On something that stands on a page: everyone who has the page. */
    ALL,

    /** The players with a {@link com.aboff.core.model.entity.dh.JournalGrant}. */
    SOME
}
