package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.UpdateCampaignFearRequest;
import com.aboff.core.model.dto.dh.request.UpdateCampaignGmNotesRequest;
import com.aboff.core.model.dto.dh.request.UpdateCompanionAccessRequest;
import com.aboff.core.model.dto.dh.request.UpdateTransformationAccessRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests that a campaign or character sheet save which overlaps another one keeps both changes.
 * <p>
 * Each test holds one change open in a transaction, starts the other, and then commits the first.
 * The class is not transactional, because both sides have to commit; it removes its rows itself.
 * </p>
 */
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
class CampaignOverlappingSavesIntegrationTest {

    @Autowired
    private CampaignService campaignService;

    @Autowired
    private CharacterSheetService characterSheetService;

    @Autowired
    private CampaignRepository campaignRepository;

    @Autowired
    private CharacterSheetRepository characterSheetRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private User gm;
    private Long campaignId;
    private Long sheetId;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        gm = userRepository.save(User.builder()
                .username("overlap-gm").email("overlap-gm@example.com").role(Role.USER).build());
        CharacterSheet sheet = characterSheetRepository.save(createSheet());
        sheetId = sheet.getId();
        campaignId = campaignRepository.save(Campaign.builder()
                .name("Overlap").creator(gm).playerCharacters(Set.of(sheet)).build()).getId();
        CustomUserDetails details = new CustomUserDetails(gm);
        auth = new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
    }

    @AfterEach
    void tearDown() {
        campaignRepository.deleteById(campaignId);
        characterSheetRepository.deleteById(sheetId);
        userRepository.delete(gm);
    }

    @Test
    void updateGmNotes_WhileFearIsSaved_KeepsFear() throws Exception {
        overlap(
                () -> campaignRepository.findActiveByIdForUpdate(campaignId).orElseThrow().setFear(7),
                () -> campaignService.updateGmNotes(campaignId,
                        UpdateCampaignGmNotesRequest.builder().gmNotes("new").build(), auth));

        assertCampaign(7, "new");
    }

    @Test
    void updateFear_WhileGmNotesAreSaved_KeepsGmNotes() throws Exception {
        overlap(
                () -> campaignRepository.findActiveByIdForUpdate(campaignId).orElseThrow().setGmNotes("new"),
                () -> campaignService.updateFear(campaignId,
                        UpdateCampaignFearRequest.builder().fear(7).build(), auth));

        assertCampaign(7, "new");
    }

    @Test
    void updateTransformationAccess_WhileHitPointsAreSaved_KeepsHitPoints() throws Exception {
        overlap(
                () -> characterSheetRepository.findActiveByIdForUpdate(sheetId).orElseThrow().setHitPointMarked(3),
                () -> campaignService.updateTransformationAccess(campaignId, sheetId,
                        UpdateTransformationAccessRequest.builder().enabled(true).build(), auth));

        CharacterSheet saved = characterSheetRepository.findById(sheetId).orElseThrow();
        assertThat(saved.getHitPointMarked()).isEqualTo(3);
        assertThat(saved.isTransformationEnabled()).isTrue();
    }

    @Test
    void updateCompanionAccess_WhileHitPointsAreSaved_KeepsHitPoints() throws Exception {
        overlap(
                () -> characterSheetRepository.findActiveByIdForUpdate(sheetId).orElseThrow().setHitPointMarked(3),
                () -> campaignService.updateCompanionAccess(campaignId, sheetId,
                        UpdateCompanionAccessRequest.builder().enabled(true).build(), auth));

        CharacterSheet saved = characterSheetRepository.findById(sheetId).orElseThrow();
        assertThat(saved.getHitPointMarked()).isEqualTo(3);
        assertThat(saved.isCompanionsEnabled()).isTrue();
    }

    @Test
    void deleteCharacterSheet_WhileItIsApproved_LeavesTheRoster() throws Exception {
        inTransaction(() -> {
            Campaign campaign = campaignRepository.findById(campaignId).orElseThrow();
            campaign.getPendingCharacterSheets().addAll(campaign.getPlayerCharacters());
            campaign.getPlayerCharacters().clear();
        });

        overlap(
                () -> campaignService.approveCharacterSheet(campaignId, sheetId, auth),
                () -> characterSheetService.deleteCharacterSheet(sheetId, auth));

        inTransaction(() -> {
            Campaign campaign = campaignRepository.findById(campaignId).orElseThrow();
            assertThat(campaign.getPendingCharacterSheets()).isEmpty();
            assertThat(campaign.getPlayerCharacters()).isEmpty();
        });
        assertThat(characterSheetRepository.findById(sheetId).orElseThrow().isDeleted()).isTrue();
    }

    @Test
    void submitCharacterSheet_WhileItIsDeleted_IsRefused() {
        inTransaction(() -> campaignRepository.findById(campaignId).orElseThrow().getPlayers().add(gm));

        assertRefusedWhileDeleted(() -> campaignService.submitCharacterSheet(campaignId, sheetId, auth));
    }

    @Test
    void addNonPlayerCharacter_WhileItIsDeleted_IsRefused() {
        assertRefusedWhileDeleted(() -> campaignService.addNonPlayerCharacter(campaignId, sheetId, auth));
    }

    private void assertRefusedWhileDeleted(Runnable addToRoster) {
        inTransaction(() -> campaignRepository.findById(campaignId).orElseThrow().getPlayerCharacters().clear());

        assertThatThrownBy(() -> overlap(
                () -> characterSheetService.deleteCharacterSheet(sheetId, auth),
                addToRoster))
                .hasCauseInstanceOf(EntityNotFoundException.class);
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> work.run());
    }

    /**
     * Runs the second save while the first is written but not committed.
     *
     * @param first  the change to hold open
     * @param second the save that must wait for it
     */
    private void overlap(Runnable first, Runnable second) throws Exception {
        CompletableFuture<Void> waiting = new TransactionTemplate(transactionManager).execute(status -> {
            first.run();
            CompletableFuture<Void> started = CompletableFuture.runAsync(second);
            assertThatThrownBy(() -> started.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return started;
        });
        waiting.get(5, TimeUnit.SECONDS);
    }

    private void assertCampaign(int fear, String gmNotes) {
        Campaign saved = campaignRepository.findById(campaignId).orElseThrow();
        assertThat(saved.getFear()).isEqualTo(fear);
        assertThat(saved.getGmNotes()).isEqualTo(gmNotes);
    }

    private CharacterSheet createSheet() {
        return CharacterSheet.builder()
                .name("Overlap Hero").level(1).owner(gm).evasion(10)
                .armorMax(1).armorMarked(0).majorDamageThreshold(5).severeDamageThreshold(10)
                .agilityModifier(0).agilityMarked(false).strengthModifier(0).strengthMarked(false)
                .finesseModifier(0).finesseMarked(false).instinctModifier(0).instinctMarked(false)
                .presenceModifier(0).presenceMarked(false).knowledgeModifier(0).knowledgeMarked(false)
                .hitPointMax(6).hitPointMarked(0).stressMax(6).stressMarked(0)
                .hopeMax(6).hopeMarked(2).gold(0)
                .build();
    }
}
