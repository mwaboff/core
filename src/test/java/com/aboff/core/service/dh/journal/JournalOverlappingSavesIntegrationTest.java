package com.aboff.core.service.dh.journal;

import com.aboff.core.event.CharacterRenamed;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests that changes to a journal which overlap wait for each other. The class is not transactional,
 * because both sides have to commit; it removes its rows itself.
 */
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
class JournalOverlappingSavesIntegrationTest {

    @Autowired
    private JournalPageService pageService;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User gameMaster;
    private Campaign campaign;
    private CharacterSheet maren;

    @BeforeEach
    void setUp() {
        inTransaction(() -> {
            JournalFixture fixture = new JournalFixture(entityManager);
            gameMaster = fixture.person("journal-overlap-gm", Role.USER);
            campaign = fixture.campaign("Overlap", gameMaster);
            maren = fixture.sheet("Maren", gameMaster);
            campaign.getPlayerCharacters().add(maren);
        });
    }

    @AfterEach
    void tearDown() {
        inTransaction(() -> {
            entityManager.remove(entityManager.find(Campaign.class, campaign.getId()));
            entityManager.remove(entityManager.find(CharacterSheet.class, maren.getId()));
            entityManager.flush();
            entityManager.remove(entityManager.find(User.class, gameMaster.getId()));
        });
    }

    @Test
    void aCharacterRenamedWhileThePageIsMadeGivesItTheNewName() throws Exception {
        Authentication auth = new TestingAuthenticationToken(new CustomUserDetails(gameMaster), null);
        CreateJournalPageRequest request = new CreateJournalPageRequest(
                JournalPageKind.CHARACTER, null, null, null, maren.getId(), null, null);

        CompletableFuture<Void> renaming = new TransactionTemplate(transactionManager).execute(status -> {
            pageService.createPage(campaign.getId(), request, auth);
            CompletableFuture<Void> started = CompletableFuture.runAsync(() -> inTransaction(
                    () -> eventPublisher.publishEvent(new CharacterRenamed(maren.getId(), "Maren the brave"))));
            assertThatThrownBy(() -> started.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return started;
        });
        renaming.get(5, TimeUnit.SECONDS);

        inTransaction(() -> assertThat(entityManager
                .createQuery("SELECT p FROM JournalPage p WHERE p.campaign.id = :id", JournalPage.class)
                .setParameter("id", campaign.getId()).getSingleResult().getTitle()).isEqualTo("Maren the brave"));
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
    }
}
