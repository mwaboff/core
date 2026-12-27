package com.aboff.core.service.dh.journal;

/**
 * The campaign's Fear.
 *
 * @param value how much there is
 * @param isShared whether players see it; always true in a player's journal
 */
record VisibleFear(int value, boolean isShared) {
}
