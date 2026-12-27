package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.PictureRefusedException;
import com.aboff.core.exception.PictureRefusedException.Reason;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPictureRequest;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.util.PlainTextUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Stores the pictures of a campaign's journal and hands them out. The browser has made them small
 * before; here they are only checked, never opened.
 */
@Service
@RequiredArgsConstructor
public class JournalPictureService {

    private static final int MAX_TITLE_LENGTH = 200;

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalPictureRepository pictureRepository;
    private final JournalPictureCleanup pictureCleanup;
    private final PictureFolder pictureFolder;
    private final CampaignRepository campaignRepository;
    private final AuditLogger auditLogger;
    private final PlatformTransactionManager transactionManager;
    private final Clock clock;

    /** Held until a picture counts, or two at once could both take the last room on the server. */
    private final Lock uploads = new ReentrantLock();

    /**
     * Finds the file of a picture for somebody who may see it. The isolation matters, see
     * {@link JournalVisibility}.
     *
     * @param campaignId the ID of the campaign
     * @param pictureId the ID of the picture
     * @param isSmall whether the small file is wanted
     * @param auth the current user
     * @return the JPEG
     * @throws EntityNotFoundException if the user has no access or sees nothing that uses the picture, or
     *                                 the campaign has no such picture
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Resource getFile(Long campaignId, String pictureId, boolean isSmall, Authentication auth) {
        if (!journalVisibility.isPictureVisible(journalAccess.member(campaignId, auth), pictureId)) {
            throw JournalAccess.notFound();
        }
        return pictureFolder.find(pictureId, isSmall).orElseThrow(JournalAccess::notFound);
    }

    /**
     * Adds a picture. Until a page or text uses it, only game masters see it.
     *
     * @param campaignId the ID of the campaign
     * @param large the picture as a JPEG
     * @param small the same picture as a small JPEG
     * @param title what it shows, or null
     * @param auth the current user
     * @return the picture
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws InvalidFieldException if the title is too long
     * @throws PictureRefusedException if a file isn't as it should be, or there is no room
     * @throws IllegalStateException if the campaign has ended
     */
    public JournalPictureResponse addPicture(Long campaignId, MultipartFile large, MultipartFile small, String title,
                                             Authentication auth) {
        uploads.lock();
        try {
            return new TransactionTemplate(transactionManager)
                    .execute(_ -> store(campaignId, large, small, title, auth));
        } finally {
            uploads.unlock();
        }
    }

    /**
     * Changes the title of a picture.
     *
     * @param campaignId the ID of the campaign
     * @param pictureId the ID of the picture
     * @param request the title
     * @param auth the current user
     * @return the picture
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such picture
     * @throws IllegalStateException if the campaign has ended
     */
    @Transactional
    public JournalPictureResponse updatePicture(Long campaignId, String pictureId, UpdateJournalPictureRequest request,
                                                Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        JournalPicture picture = pictureRepository.findOfCampaign(campaignId, pictureId)
                .orElseThrow(JournalAccess::notFound);
        picture.setTitle(tidy(request.title()));
        log(AuditAction.CAMPAIGN_JOURNAL_PICTURE_UPDATED, campaignId, pictureId, auth);
        return toResponse(picture);
    }

    /**
     * Makes what an answer says about a picture.
     *
     * @param picture the picture
     * @return the answer
     */
    static JournalPictureResponse toResponse(JournalPicture picture) {
        return new JournalPictureResponse(picture.getId(), picture.getTitle(), picture.getWidth(), picture.getHeight());
    }

    private JournalPictureResponse store(Long campaignId, MultipartFile large, MultipartFile small, String title,
                                         Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        JpegHeader header = check(large, JournalLimits.PICTURE_BYTES, JournalLimits.PICTURE_SIDE);
        check(small, JournalLimits.SMALL_PICTURE_BYTES, JournalLimits.SMALL_PICTURE_SIDE);
        String tidyTitle = title == null ? "" : tidy(title);
        if (tidyTitle.length() > MAX_TITLE_LENGTH) {
            throw new InvalidFieldException("title", "Title must not exceed %d characters".formatted(MAX_TITLE_LENGTH));
        }
        int size = Math.toIntExact(large.getSize() + small.getSize());
        checkRoom(campaignId, size);

        JournalPicture picture = pictureRepository.save(JournalPicture.builder()
                .campaign(campaignRepository.getReferenceById(campaignId))
                .title(tidyTitle)
                .width(header.width())
                .height(header.height())
                .sizeBytes(size)
                .createdAt(LocalDateTime.now(clock))
                .build());
        deleteFilesUnlessCommitted(picture.getId());
        pictureFolder.write(picture.getId(), large, small);
        log(AuditAction.CAMPAIGN_JOURNAL_PICTURE_ADDED, campaignId, picture.getId(), auth);
        return toResponse(picture);
    }

    private JpegHeader check(MultipartFile file, int maxBytes, int maxSide) {
        if (file.getSize() > maxBytes) {
            throw new PictureRefusedException(Reason.TOO_LARGE);
        }
        try (InputStream in = file.getInputStream()) {
            return JpegHeader.read(in)
                    .filter(header -> Math.max(header.width(), header.height()) <= maxSide)
                    .orElseThrow(() -> new PictureRefusedException(Reason.NOT_A_PICTURE));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void checkRoom(Long campaignId, int size) {
        if (!hasRoom(campaignId, size)) {
            pictureCleanup.deleteUnused(campaignId);
            if (!hasRoom(campaignId, size)) {
                throw new PictureRefusedException(Reason.CAMPAIGN_FULL);
            }
        }
        if (pictureRepository.sumBytes() + size > JournalLimits.ALL_PICTURES_BYTES || pictureFolder.isFull()) {
            throw new PictureRefusedException(Reason.SERVER_FULL);
        }
    }

    private boolean hasRoom(Long campaignId, int size) {
        return pictureRepository.countOfCampaign(campaignId) < JournalLimits.PICTURES
                && pictureRepository.sumBytesOfCampaign(campaignId) + size <= JournalLimits.PICTURES_BYTES;
    }

    private void deleteFilesUnlessCommitted(String pictureId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    pictureFolder.delete(pictureId);
                }
            }
        });
    }

    private String tidy(String title) {
        return PlainTextUtil.tidy(title).strip();
    }

    private void log(AuditAction action, Long campaignId, String pictureId, Authentication auth) {
        auditLogger.log(action, AuditContext.forUser(auth).withCampaignId(campaignId).build(),
                "journal_picture_id: " + pictureId);
    }
}
