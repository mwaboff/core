package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.PictureRefusedException;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

import static com.aboff.core.service.dh.journal.TestPictures.filesOf;
import static com.aboff.core.service.dh.journal.TestPictures.jpeg;
import static com.aboff.core.service.dh.journal.TestPictures.large;
import static com.aboff.core.service.dh.journal.TestPictures.small;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests what happens to pictures nobody uses, and to those that are added at the same moment. The class
 * is not transactional, because files are deleted only after a commit; it removes its rows itself.
 */
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
class JournalPictureCleanupIntegrationTest {

    @Autowired
    private JournalPictureCleanup cleanup;

    @Autowired
    private JournalPictureService pictureService;

    @Autowired
    private JournalPageService pageService;

    @Autowired
    private PictureFolder pictureFolder;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private JournalFixture fixture;
    private User gameMaster;
    private Campaign campaign;
    private Campaign second;

    @BeforeEach
    void setUp() {
        inTransaction(() -> {
            fixture = new JournalFixture(entityManager);
            gameMaster = fixture.person("cleanup-gm", Role.USER);
            campaign = fixture.campaign("Alpha", gameMaster);
            second = fixture.campaign("Beta", gameMaster);
        });
    }

    @AfterEach
    void tearDown() {
        inTransaction(() -> {
            entityManager.createQuery("SELECT p.id FROM JournalPicture p", String.class).getResultList()
                    .forEach(pictureFolder::delete);
            entityManager.createQuery("SELECT c FROM Campaign c WHERE c.creator.id = :id", Campaign.class)
                    .setParameter("id", gameMaster.getId()).getResultList().forEach(entityManager::remove);
            entityManager.flush();
            entityManager.remove(entityManager.find(User.class, gameMaster.getId()));
        });
    }

    @Test
    void whatNoPageAndNoTextUsesGoesAfterAWeek() {
        JournalPicture unused = picture(campaign, 8);
        JournalPicture unusedElsewhere = picture(second, 8);
        JournalPicture isNew = picture(campaign, 6);
        JournalPicture onHiddenPage = picture(campaign, 8);
        JournalPicture inText = picture(campaign, 8);
        JournalPicture inOtherSpelling = picture(campaign, 8);
        JournalPicture inLine = picture(campaign, 8);
        inTransaction(() -> {
            JournalPage page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
            page.setPicture(onHiddenPage);
            fixture.part(page, JournalAudienceKind.GM, null, "One\n\n![x](picture:%s)".formatted(inText.getId()));
            fixture.part(page, JournalAudienceKind.GM, null, "![x][m]\n\n[m]: PICTURE&#58;" + inOtherSpelling.getId());
            JournalFixture.asLine(fixture.part(page, JournalAudienceKind.GM, null, "![x](picture:%s)".formatted(inLine.getId())));
        });

        cleanup.cleanUp();

        assertGone(unused, unusedElsewhere);
        assertThere(isNew, onHiddenPage, inText, inOtherSpelling, inLine);
    }

    @Test
    void thePictureOfADeletedPageGoes() {
        JournalPicture picture = picture(campaign, 8);
        JournalPage page = new TransactionTemplate(transactionManager).execute(_ -> {
            JournalPage map = fixture.page(campaign, JournalPageKind.MAP, "Map");
            map.setPicture(picture);
            return map;
        });
        cleanup.cleanUp();
        assertThere(picture);

        pageService.deletePage(campaign.getId(), page.getId(), auth());
        cleanup.cleanUp();

        assertGone(picture);
    }

    /** The clean-up of a full campaign is part of the upload. If that is refused, nothing was deleted. */
    @Test
    void aRefusedUploadBringsBackWhatWasCleanedUpForIt() {
        JournalPicture unused = picture(campaign, 8);
        JournalPicture isNew = picture(campaign, 0);
        inTransaction(() -> entityManager.find(JournalPicture.class, isNew.getId())
                .setSizeBytes(Math.toIntExact(JournalLimits.PICTURES_BYTES)));

        assertThat(isAdded(campaign, jpeg(8, 8))).isFalse();

        assertThere(unused, isNew);
    }

    @Test
    void thePicturesOfADeletedCampaignGoAfterAMonth() {
        JournalPicture deletedLongAgo = picture(campaign, 50);
        JournalPicture deletedLately = picture(second, 50);
        inTransaction(() -> {
            fixture.page(campaign, JournalPageKind.MAP, "Map").setPicture(deletedLongAgo);
            entityManager.find(Campaign.class, campaign.getId()).setDeletedAt(LocalDateTime.now().minusDays(31));
            entityManager.find(Campaign.class, second.getId()).setDeletedAt(LocalDateTime.now().minusDays(29));
        });

        cleanup.cleanUp();

        assertGone(deletedLongAgo);
        assertThere(deletedLately);
    }

    @Test
    void filesWithoutAPictureGoAfterADay() throws Exception {
        JournalPicture picture = picture(campaign, 0);
        Path stray = Files.createFile(TestPictures.FOLDER.resolve("n2w2n2w2n2w2.jpg"));
        cleanup.cleanUp();
        assertThat(stray).exists();

        for (Path file : List.of(stray, TestPictures.FOLDER.resolve(picture.getId() + ".jpg"))) {
            Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(Duration.ofHours(25))));
        }
        cleanup.cleanUp();

        assertThat(stray).doesNotExist();
        assertThere(picture);
    }

    /** A page that gets an old picture at the same moment keeps it: the clean-up waits for it. */
    @Test
    void aPictureThatIsJustBeingUsedStays() throws Exception {
        JournalPicture picture = picture(campaign, 8);
        CreateJournalPageRequest request = new CreateJournalPageRequest(
                JournalPageKind.MAP, "Map", null, picture.getId(), null, null, null);

        CompletableFuture<Void> cleaning = new TransactionTemplate(transactionManager).execute(_ -> {
            pageService.createPage(campaign.getId(), request, auth());
            CompletableFuture<Void> started = CompletableFuture.runAsync(cleanup::cleanUp);
            assertThatThrownBy(() -> started.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return started;
        });
        cleaning.get(5, TimeUnit.SECONDS);

        assertThere(picture);
    }

    /** Two campaigns, so that no campaign lock keeps the uploads apart. Together they don't fit. */
    @Test
    void theLastRoomOnTheServerIsTakenOnce() {
        byte[] bytes = jpeg(8, 8);
        inTransaction(() -> {
            JournalPicture others = fixture.picture(fixture.campaign("Gamma", gameMaster), "");
            others.setSizeBytes(Math.toIntExact(JournalLimits.ALL_PICTURES_BYTES - 3L * bytes.length));
        });

        List<CompletableFuture<Boolean>> uploads = Stream.of(campaign, second, campaign, second)
                .map(owner -> CompletableFuture.supplyAsync(() -> isAdded(owner, bytes)))
                .toList();

        assertThat(uploads.stream().map(CompletableFuture::join)).containsOnlyOnce(true);
    }

    private boolean isAdded(Campaign owner, byte[] bytes) {
        try {
            pictureService.addPicture(owner.getId(), large(bytes), small(bytes), null, auth());
            return true;
        } catch (PictureRefusedException _) {
            return false;
        }
    }

    private JournalPicture picture(Campaign owner, int daysOld) {
        return new TransactionTemplate(transactionManager).execute(_ -> {
            JournalPicture picture = fixture.persist(JournalPicture.builder().campaign(owner).title("")
                    .width(8).height(8).sizeBytes(1).createdAt(LocalDateTime.now().minusDays(daysOld)).build());
            TestPictures.store(pictureFolder, picture, "");
            return picture;
        });
    }

    private void assertGone(JournalPicture... pictures) {
        for (JournalPicture picture : pictures) {
            assertThat(isStored(picture)).isFalse();
            assertThat(filesOf(picture.getId())).isEmpty();
        }
    }

    private void assertThere(JournalPicture... pictures) {
        for (JournalPicture picture : pictures) {
            assertThat(isStored(picture)).isTrue();
            assertThat(filesOf(picture.getId())).hasSize(2);
        }
    }

    private boolean isStored(JournalPicture picture) {
        return entityManager.createQuery("SELECT COUNT(p) FROM JournalPicture p WHERE p.id = :id", Long.class)
                .setParameter("id", picture.getId()).getSingleResult() == 1;
    }

    private Authentication auth() {
        return new TestingAuthenticationToken(new CustomUserDetails(gameMaster), null);
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(_ -> work.run());
    }
}
