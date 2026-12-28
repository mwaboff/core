package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.CardTokensDto;
import com.aboff.core.model.dto.dh.request.AdvancementChoice;
import com.aboff.core.model.dto.dh.request.CreateCompanionRequest;
import com.aboff.core.model.dto.dh.request.CreateCompanionTrainingRequest;
import com.aboff.core.model.dto.dh.request.CreateExperienceRequest;
import com.aboff.core.model.dto.dh.request.LevelUpRequest;
import com.aboff.core.model.dto.dh.request.UpdateCharacterSheetRequest;
import com.aboff.core.model.dto.dh.request.UpdateCompanionRequest;
import com.aboff.core.model.dto.dh.request.UpdateExperienceRequest;
import com.aboff.core.model.dto.dh.response.CompanionResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.enums.AdvancementType;
import com.aboff.core.model.enums.CompanionTrainingOption;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CharacterSheetCardTokensRepository;
import com.aboff.core.repository.dh.CharacterSheetDomainCardRepository;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.repository.dh.DomainCardRepository;
import com.aboff.core.repository.dh.DomainRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.CharacterSheetService;
import com.aboff.core.service.dh.CompanionService;
import com.aboff.core.service.dh.ExperienceService;
import com.aboff.core.service.dh.LevelUpService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks that a character sheet save is all or nothing, and that saves of one sheet, or of what
 * belongs to it, take turns and keep each other's changes.
 * <p>
 * Not {@code @Transactional}: a transaction around the test would hide both, so the data is
 * removed by hand.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
class CharacterSheetSaveTransactionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CharacterSheetService characterSheetService;

    @Autowired
    private ExperienceService experienceService;

    @Autowired
    private CompanionService companionService;

    @Autowired
    private LevelUpService levelUpService;

    @Autowired
    private CharacterSheetRepository characterSheetRepository;

    @Autowired
    private CharacterSheetDomainCardRepository characterSheetDomainCardRepository;

    @Autowired
    private CharacterSheetCardTokensRepository cardTokensRepository;

    @Autowired
    private DomainCardRepository domainCardRepository;

    @Autowired
    private DomainRepository domainRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transaction;

    private User player;
    private Expansion expansion;
    private Domain domain;
    private DomainCard card;
    private CharacterSheet sheet;
    private CharacterSheetDomainCard heldCard;

    @BeforeEach
    void setUp() {
        player = userRepository.save(User.builder()
                .username("saver").email("saver@example.com").role(Role.USER).build());
        expansion = expansionRepository.save(Expansion.builder().name("Save Test Book").isPublished(true).build());
        domain = domainRepository.save(
                Domain.builder().name("Save Test").expansion(expansion).isOfficial(false).build());
        card = domainCardRepository.save(DomainCard.builder()
                .name("Example Card").expansion(expansion).isOfficial(false).associatedDomain(domain)
                .level(1).recallCost(0).type(DomainCardType.SPELL).build());
        sheet = characterSheetRepository.save(CharacterSheet.builder()
                .name("Example").level(2).majorDamageThreshold(3).severeDamageThreshold(6).owner(player).build());
        heldCard = characterSheetDomainCardRepository.save(CharacterSheetDomainCard.builder()
                .characterSheet(sheet).domainCard(card).equipped(true).build());
    }

    @AfterEach
    void tearDown() {
        cardTokensRepository.deleteAll();
        characterSheetDomainCardRepository.deleteById(heldCard.getId());
        characterSheetRepository.deleteById(sheet.getId());
        domainCardRepository.deleteById(card.getId());
        domainRepository.deleteById(domain.getId());
        expansionRepository.deleteById(expansion.getId());
        userRepository.deleteById(player.getId());
    }

    @Test
    void aRejectedEntryUndoesTheWholeSave() throws Exception {
        long notHeld = card.getId() + 1;

        mockMvc.perform(put("/api/dh/character-sheets/{id}", sheet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"hopeMarked": 2,
                                 "cardTokens": [{"cardId": %d, "tokens": 3}, {"cardId": %d, "tokens": 3}]}"""
                                .formatted(card.getId(), notHeld))
                        .with(user(new CustomUserDetails(player))))
                .andExpect(status().isNotFound());

        assertThat(characterSheetRepository.findById(sheet.getId()).orElseThrow().getHopeMarked()).isZero();
        assertThat(cardTokensRepository.count()).isZero();
    }

    @Test
    void twoFirstSavesAtOnceTakeTurnsAndLeaveOneEntry() throws Exception {
        runWhileFirstIsUncommitted(() -> saveTokens(1), () -> saveTokens(2));

        assertThat(cardTokensRepository.findAll()).extracting(CharacterSheetCardTokens::getTokens).containsExactly(2);
    }

    @Test
    void aNotesSaveKeepsHitPointsMarkedAtTheSameMoment() throws Exception {
        runWhileFirstIsUncommitted(this::markHitPoints,
                () -> characterSheetService.updateNotes(sheet.getId(), "Example.", asPlayer()));

        assertThat(savedSheet().getHitPointMarked()).isEqualTo(2);
        assertThat(savedSheet().getNotes()).isEqualTo("Example.");
    }

    @Test
    void anExperienceSaveKeepsHitPointsMarkedAtTheSameMoment() throws Exception {
        runWhileFirstIsUncommitted(this::markHitPoints, () -> experienceService.createExperience(
                CreateExperienceRequest.builder().characterSheetId(sheet.getId()).description("Example").build(),
                asPlayer()));

        assertThat(savedSheet().getHitPointMarked()).isEqualTo(2);
    }

    @Test
    void aLevelUpAndItsUndoKeepHitPointsMarkedAtTheSameMoment() throws Exception {
        runWhileFirstIsUncommitted(this::markHitPoints, () -> levelUpService.levelUp(sheet.getId(),
                LevelUpRequest.builder().advancements(List.of(
                        AdvancementChoice.builder().type(AdvancementType.GAIN_HP).build(),
                        AdvancementChoice.builder().type(AdvancementType.GAIN_STRESS).build())).build(),
                asPlayer()));
        assertThat(savedSheet().getHitPointMarked()).isEqualTo(2);

        runWhileFirstIsUncommitted(() -> saveHitPoints(1), () -> levelUpService.undoLevelUp(sheet.getId(), asPlayer()));
        assertThat(savedSheet().getHitPointMarked()).isEqualTo(1);
        assertThat(savedSheet().getLevel()).isEqualTo(2);
    }

    @Test
    void removingATrainingKeepsHitPointsMarkedAtTheSameMoment() throws Exception {
        long companionId = createCompanion();
        CompanionResponse trained = companionService.addTraining(companionId, CreateCompanionTrainingRequest.builder()
                .option(CompanionTrainingOption.LIGHT_IN_THE_DARK).build(), asPlayer());
        long trainingId = trained.getTrainings().getFirst().getId();
        int hopeMax = savedSheet().getHopeMax();
        save(UpdateCharacterSheetRequest.builder().hopeMarked(hopeMax + 1).build());

        runWhileFirstIsUncommitted(this::markHitPoints,
                () -> companionService.removeTraining(companionId, trainingId, asPlayer()));

        assertThat(savedSheet().getHitPointMarked()).isEqualTo(2);
        assertThat(savedSheet().getHopeMarked()).isEqualTo(hopeMax);
    }

    @Test
    void twoSavesOfOneCompanionKeepEachOther() throws Exception {
        long companionId = createCompanion();

        runWhileFirstIsUncommitted(
                () -> companionService.updateCompanion(companionId,
                        UpdateCompanionRequest.builder().stressMarked(1).build(), asPlayer()),
                () -> companionService.updateCompanion(companionId,
                        UpdateCompanionRequest.builder().name("Renamed").build(), asPlayer()));

        CompanionResponse saved = companionService.getCompanionById(companionId, null, asPlayer());
        assertThat(saved.getStressMarked()).isEqualTo(1);
        assertThat(saved.getName()).isEqualTo("Renamed");
    }

    @Test
    void twoSavesOfOneExperienceKeepEachOther() throws Exception {
        long experienceId = experienceService.createExperience(
                CreateExperienceRequest.builder().characterSheetId(sheet.getId()).description("Example").build(),
                asPlayer()).getId();

        runWhileFirstIsUncommitted(
                () -> experienceService.updateExperience(experienceId,
                        UpdateExperienceRequest.builder().modifier(3).build(), asPlayer()),
                () -> experienceService.updateExperience(experienceId,
                        UpdateExperienceRequest.builder().description("Renamed").build(), asPlayer()));

        assertThat(experienceService.getExperienceById(experienceId, null, asPlayer()).getModifier()).isEqualTo(3);
        assertThat(experienceService.getExperienceById(experienceId, null, asPlayer()).getDescription()).isEqualTo("Renamed");
    }

    private void runWhileFirstIsUncommitted(Runnable first, Runnable second) throws Exception {
        CompletableFuture<Void> secondRun = transaction.execute(status -> {
            first.run();
            // Sends the first save to the database, as the end of its own request would.
            characterSheetRepository.flush();
            CompletableFuture<Void> running = CompletableFuture.runAsync(second);
            // Long enough for the second save to finish if nothing makes it wait.
            assertThat(running).failsWithin(Duration.ofMillis(500)).withThrowableOfType(TimeoutException.class);
            return running;
        });
        secondRun.get(10, TimeUnit.SECONDS);
    }

    private void markHitPoints() {
        saveHitPoints(2);
    }

    private void saveHitPoints(int marked) {
        save(UpdateCharacterSheetRequest.builder().hitPointMarked(marked).build());
    }

    private void saveTokens(int tokens) {
        save(UpdateCharacterSheetRequest.builder()
                .cardTokens(List.of(new CardTokensDto(card.getId(), tokens))).build());
    }

    private void save(UpdateCharacterSheetRequest request) {
        characterSheetService.updateCharacterSheet(sheet.getId(), request, asPlayer());
    }

    private long createCompanion() {
        return companionService.createCompanion(CreateCompanionRequest.builder()
                .characterSheetId(sheet.getId()).name("Example").attackName("Bite")
                .attackRange(Range.MELEE).damageDice(DiceType.D6).build(), asPlayer()).getId();
    }

    private CharacterSheet savedSheet() {
        return characterSheetRepository.findById(sheet.getId()).orElseThrow();
    }

    private Authentication asPlayer() {
        return new TestingAuthenticationToken(new CustomUserDetails(player), null);
    }
}
