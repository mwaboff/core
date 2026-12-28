package com.aboff.core.service.dh.journal;

/**
 * Whose rights an answer is made for. Only {@link JournalAccess} makes one.
 *
 * @param campaignId the campaign whose journal is read or changed
 * @param userId the user; for a game master who reads as one of the players, that player
 * @param isGameMaster whether they run the campaign and see everything
 */
record JournalViewer(Long campaignId, Long userId, boolean isGameMaster) {
}
