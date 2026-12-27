package com.aboff.core.service.dh.journal;

import com.aboff.core.model.enums.JournalItemType;

/**
 * Names something in the journal that has an audience of its own.
 *
 * @param type what it is
 * @param id its ID
 */
record JournalItem(JournalItemType type, String id) {
}
