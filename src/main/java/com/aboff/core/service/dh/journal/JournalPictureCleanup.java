package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.repository.dh.CampaignRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

import static java.util.stream.Collectors.toSet;

/**
 * Deletes pictures that nothing uses any more. Nobody deletes one by hand: it goes once no page and no
 * text has it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
class JournalPictureCleanup {

    /** Somebody may still be writing the page a new picture is for. */
    private static final Duration UNUSED_PICTURES_STAY = Duration.ofDays(7);

    private static final Duration PICTURES_OF_DELETED_CAMPAIGNS_STAY = Duration.ofDays(30);

    private static final Duration STRAY_FILES_STAY = Duration.ofDays(1);

    private final JournalPictureRepository pictureRepository;
    private final JournalPartRepository partRepository;
    private final CampaignRepository campaignRepository;
    private final PictureFolder pictureFolder;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    /**
     * Cleans up every campaign, then the folder. Runs daily at 3:30, after the backup.
     */
    @Scheduled(cron = "0 30 3 * * *")
    public void cleanUp() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        for (Long campaignId : pictureRepository.findCampaignIds()) {
            try {
                transaction.executeWithoutResult(_ -> cleanUp(campaignId));
            } catch (RuntimeException e) {
                log.error("Couldn't clean up the pictures of campaign {}", campaignId, e);
            }
        }
        int files = pictureFolder.deleteStrays(pictureRepository.findAllIds(), clock.instant().minus(STRAY_FILES_STAY));
        log.info("Deleted {} picture files that belonged to no picture", files);
    }

    /**
     * Deletes the pictures of a campaign that no page and no text uses, except new ones. Call it only in a
     * transaction that has locked the campaign, or a page could get one of them at the same moment.
     *
     * @param campaignId the ID of the campaign
     */
    void deleteUnused(Long campaignId) {
        Set<String> unused = new HashSet<>(
                pictureRepository.findIdsOnNoPage(campaignId, LocalDateTime.now(clock).minus(UNUSED_PICTURES_STAY)));
        if (!unused.isEmpty()) {
            partRepository.findTexts(campaignId).forEach(text -> unused.removeAll(JournalText.pictures(text)));
        }
        delete(campaignId, unused);
    }

    private void cleanUp(Long campaignId) {
        if (campaignRepository.findActiveByIdForUpdate(campaignId).isPresent()) {
            deleteUnused(campaignId);
        } else if (wasDeletedLongAgo(campaignRepository.getReferenceById(campaignId))) {
            delete(campaignId, pictureRepository.findAllOfCampaign(campaignId).stream()
                    .map(JournalPicture::getId)
                    .collect(toSet()));
        }
    }

    private boolean wasDeletedLongAgo(Campaign campaign) {
        return campaign.getDeletedAt().isBefore(LocalDateTime.now(clock).minus(PICTURES_OF_DELETED_CAMPAIGNS_STAY));
    }

    /** The files go only once the rows are gone for good. */
    private void delete(Long campaignId, Set<String> pictureIds) {
        if (pictureIds.isEmpty()) {
            return;
        }
        pictureRepository.deleteAllByIdInBatch(pictureIds);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                pictureIds.forEach(pictureFolder::delete);
                log.info("Deleted {} pictures of campaign {}", pictureIds.size(), campaignId);
            }
        });
    }
}
