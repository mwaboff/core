package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.AddEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.request.AddEncounterRunConditionRequest;
import com.aboff.core.model.dto.dh.request.CreateEncounterRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRequest;
import com.aboff.core.model.dto.dh.response.EncounterResponse;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRunAdversaryRequest;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.EncounterRunAdversary;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.enums.AdversaryType;
import com.aboff.core.model.enums.EncounterRunStatus;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.repository.dh.ExpansionRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.SearchIndexService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for what happens when two requests change the same fight or saved encounter at
 * once, and when a reset fails halfway.
 * <p>
 * Not {@code @Transactional}, unlike the other integration tests: each request needs a transaction
 * of its own here, so the test removes its own data instead.
 * </p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
class EncounterRunConcurrencyIntegrationTest {

    @Autowired
    private EncounterRunService encounterRunService;

    @Autowired
    private EncounterService encounterService;

    /** A committed encounter save writes to the search index, a table the test database does not have. */
    @MockitoBean
    private SearchIndexService searchIndexService;

    @Autowired
    private EncounterRunRepository encounterRunRepository;

    @Autowired
    private EncounterRunAdversaryRepository encounterRunAdversaryRepository;

    @Autowired
    private EncounterRepository encounterRepository;

    @Autowired
    private AdversaryRepository adversaryRepository;

    @Autowired
    private ExpansionRepository expansionRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TransactionTemplate transaction;

    private User gameMaster;
    private Expansion expansion;
    private Adversary adversary;
    private Encounter encounter;
    private Authentication auth;

    @BeforeEach
    void setUp() {
        gameMaster = userRepository.save(User.builder()
                .username("run-concurrency").email("run-concurrency@example.com").role(Role.USER).build());
        expansion = expansionRepository.save(Expansion.builder().name("Run Concurrency").isPublished(true).build());
        adversary = adversaryRepository.save(Adversary.builder()
                .name("Goblin Scout").expansion(expansion).adversaryType(AdversaryType.STANDARD).createdBy(gameMaster)
                .tier(1).difficulty(11).hitPointMax(6).stressMax(3).build());

        EncounterAdversary instance = EncounterAdversary.builder().adversary(adversary).displayOrder(0).build();
        encounter = Encounter.builder().name("Goblin Ambush").createdBy(gameMaster)
                .isOfficial(false).isPublic(false)
                .encounterAdversaries(new ArrayList<>(List.of(instance)))
                .build();
        instance.setEncounter(encounter);
        encounterRepository.save(encounter);

        auth = authFor(new CustomUserDetails(gameMaster));
    }

    @AfterEach
    void tearDown() {
        encounterRunRepository.deleteAll(
                encounterRunRepository.findByEncounter_IdAndStatus(encounter.getId(), EncounterRunStatus.ACTIVE));
        encounterRunRepository.deleteAll(
                encounterRunRepository.findByEncounter_IdAndStatus(encounter.getId(), EncounterRunStatus.COMPLETED));
        encounterRepository.deleteById(encounter.getId());
        adversaryRepository.deleteById(adversary.getId());
        expansionRepository.deleteById(expansion.getId());
        userRepository.deleteById(gameMaster.getId());
    }

    @Test
    void updateRunAdversary_WhileAnotherSaveIsUnfinished_KeepsBothChanges() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);

        duringUnfinishedRequest(
                () -> update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(2).build()),
                () -> update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().stressMarked(1).build()));

        EncounterRunAdversary saved = encounterRunAdversaryRepository.findById(instanceId).orElseThrow();
        assertThat(saved.getHitPointsMarked()).isEqualTo(2);
        assertThat(saved.getStressMarked()).isEqualTo(1);
    }

    @Test
    void addCondition_WhileTheAdversaryIsBeingMarked_KeepsBothChanges() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);

        duringUnfinishedRequest(
                () -> update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(2).build()),
                () -> addCondition(runId, instanceId));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).singleElement().satisfies(instance -> {
            assertThat(instance.getHitPointsMarked()).isEqualTo(2);
            assertThat(instance.getConditions()).hasSize(1);
        });
    }

    @Test
    void addCondition_WhileTheSameOneIsBeingAdded_KeepsOne() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);

        duringUnfinishedRequest(() -> addCondition(runId, instanceId), () -> addCondition(runId, instanceId));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries().getFirst().getConditions()).hasSize(1);
    }

    @Test
    void endGameMasterTurn_WhileAnAdversaryIsBeingMarked_ClearsItsSpotlightAndKeepsTheMarks() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);

        duringUnfinishedRequest(
                () -> update(runId, instanceId,
                        UpdateEncounterRunAdversaryRequest.builder().spotlightsTaken(1).hitPointsMarked(2).build()),
                () -> encounterRunService.endGameMasterTurn(runId, auth).getId());

        EncounterRunAdversary saved = encounterRunAdversaryRepository.findById(instanceId).orElseThrow();
        assertThat(saved.getSpotlightsTaken()).isZero();
        assertThat(saved.getHitPointsMarked()).isEqualTo(2);
    }

    @Test
    void updateRunAdversary_WhileTheGameMasterTurnEnds_DoesNotBringTheSpotlightBack() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);
        update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().spotlightsTaken(1).build());

        duringUnfinishedRequest(
                () -> encounterRunService.endGameMasterTurn(runId, auth).getId(),
                () -> update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(2).build()));

        EncounterRunAdversary saved = encounterRunAdversaryRepository.findById(instanceId).orElseThrow();
        assertThat(saved.getSpotlightsTaken()).isZero();
        assertThat(saved.getHitPointsMarked()).isEqualTo(2);
    }

    @Test
    void startRun_WhileAnotherStartIsUnfinished_ReturnsTheSameRun() {
        List<Long> runIds = duringUnfinishedRequest(this::startRun, this::startRun);

        assertThat(runIds.get(1)).isEqualTo(runIds.get(0));
    }

    @Test
    void resetRun_WhileAnotherResetIsUnfinished_LeavesOneSetOfAdversaries() {
        Long runId = startRun();

        duringUnfinishedRequest(() -> reset(runId, auth), () -> reset(runId, auth));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).hasSize(1);
    }

    @Test
    void resetRun_FailsAfterCopyingTheAdversaries_LeavesTheFightAsItWas() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);
        update(runId, instanceId, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(4).build());

        // The audit entry, written last, is the only part of a reset that asks for the username.
        Authentication failingAudit = authFor(new CustomUserDetails(gameMaster) {
            @Override
            public String getUsername() {
                throw new UnsupportedOperationException("audit failed");
            }
        });

        assertThatThrownBy(() -> reset(runId, failingAudit)).isInstanceOf(UnsupportedOperationException.class);

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).singleElement().satisfies(instance -> {
            assertThat(instance.getId()).isEqualTo(instanceId);
            assertThat(instance.getHitPointsMarked()).isEqualTo(4);
        });
    }

    @Test
    void addRunAdversary_WhileAResetIsUnfinished_AddsToTheResetFight() {
        Long runId = startRun();

        duringUnfinishedRequest(() -> reset(runId, auth), () -> add(runId));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).hasSize(2);
    }

    @Test
    void addRunAdversary_WhileAnotherAddIsUnfinished_GivesEachItsOwnPlace() {
        Long runId = startRun();

        duringUnfinishedRequest(() -> add(runId), () -> add(runId));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries())
                .extracting("displayOrder").containsExactly(0, 1, 2);
    }

    @Test
    void addRunAdversary_WhileTheFightIsBeingEnded_IsRefused() {
        Long runId = startRun();

        assertThatThrownBy(() -> duringUnfinishedRequest(
                () -> encounterRunService.completeRun(runId, auth).getId(), () -> add(runId)))
                .hasCauseInstanceOf(IllegalStateException.class);

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).hasSize(1);
    }

    @Test
    void removeRunAdversary_WhileTheSameRemovalIsUnfinished_FindsNothingToRemove() {
        Long runId = startRun();
        Long instanceId = instanceIdOf(runId);

        assertThatThrownBy(() -> duringUnfinishedRequest(
                () -> remove(runId, instanceId), () -> remove(runId, instanceId)))
                .hasCauseInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void removeRunAdversary_WhileAnotherAdversaryIsBeingMarked_KeepsTheMarks() {
        Long runId = startRun();
        Long markedId = instanceIdOf(runId);
        add(runId);
        Long removedId = encounterRunService.getRun(runId, auth).getAdversaries().getLast().getId();

        duringUnfinishedRequest(
                () -> update(runId, markedId, UpdateEncounterRunAdversaryRequest.builder().hitPointsMarked(3).build()),
                () -> remove(runId, removedId));

        assertThat(encounterRunService.getRun(runId, auth).getAdversaries()).singleElement()
                .satisfies(instance -> assertThat(instance.getHitPointsMarked()).isEqualTo(3));
    }

    @Test
    void updateEncounter_WhileItsAdversariesAreBeingSaved_AppliesTheLaterSave() {
        duringUnfinishedRequest(() -> saveAdversaries(2), () -> saveAdversaries(3));

        assertThat(savedEncounter().getAdversaries()).hasSize(3);
    }

    @Test
    void updateEncounter_OfAdversariesWhileItIsBeingRenamed_KeepsBothChanges() {
        duringUnfinishedRequest(
                () -> saveEncounter(UpdateEncounterRequest.builder().name("Renamed").build()),
                () -> saveAdversaries(2));

        assertThat(savedEncounter().getName()).isEqualTo("Renamed");
        assertThat(savedEncounter().getAdversaries()).hasSize(2);
    }

    @Test
    void addAdversaryToEncounter_WhileAnotherAddIsUnfinished_GivesEachItsOwnPlace() {
        Supplier<Long> addOne = () ->
                encounterService.addAdversaryToEncounter(encounter.getId(), adversary.getId(), auth).getId();

        duringUnfinishedRequest(addOne, addOne);

        assertThat(savedEncounter().getAdversaries())
                .extracting("displayOrder").containsExactlyInAnyOrder(0, 1, 2);
    }

    /**
     * Runs one request, sends a second before the first has committed, then lets both finish.
     *
     * @return The answers of the first and the second request
     */
    private List<Long> duringUnfinishedRequest(Supplier<Long> first, Supplier<Long> second) {
        List<CompletableFuture<Long>> waiting = new ArrayList<>();
        Long firstAnswer = transaction.execute(status -> {
            Long answer = first.get();
            encounterRunRepository.flush();
            waiting.add(CompletableFuture.supplyAsync(second));
            giveTimeToRead(waiting.getFirst());
            return answer;
        });
        return List.of(firstAnswer, waiting.getFirst().orTimeout(10, TimeUnit.SECONDS).join());
    }

    /** Gives the second request time to read what it wants to change, or to wait for the lock. */
    private void giveTimeToRead(CompletableFuture<Long> request) {
        try {
            request.get(300, TimeUnit.MILLISECONDS);
        } catch (Exception stillWaiting) {
            // Expected: the first request has not committed yet.
        }
    }

    private Long startRun() {
        return encounterRunService.startRun(encounter.getId(), null, auth).getId();
    }

    private Long reset(Long runId, Authentication caller) {
        return encounterRunService.resetRun(runId, caller).getId();
    }

    private Long update(Long runId, Long instanceId, UpdateEncounterRunAdversaryRequest request) {
        return encounterRunService.updateRunAdversary(runId, instanceId, request, auth).getId();
    }

    private Long addCondition(Long runId, Long instanceId) {
        AddEncounterRunConditionRequest request = AddEncounterRunConditionRequest.builder().name("Vulnerable").build();
        return encounterRunService.addCondition(runId, instanceId, request, auth).getId();
    }

    private Long add(Long runId) {
        AddEncounterRunAdversaryRequest request =
                AddEncounterRunAdversaryRequest.builder().adversaryId(adversary.getId()).build();
        return encounterRunService.addRunAdversary(runId, request, auth).getId();
    }

    private Long remove(Long runId, Long instanceId) {
        return encounterRunService.removeRunAdversary(runId, instanceId, auth).getId();
    }

    private Long saveAdversaries(int count) {
        return saveEncounter(UpdateEncounterRequest.builder()
                .adversaries(Collections.nCopies(count,
                        CreateEncounterRequest.AdversaryEntry.builder().adversaryId(adversary.getId()).build()))
                .build());
    }

    private Long saveEncounter(UpdateEncounterRequest request) {
        return encounterService.updateEncounter(encounter.getId(), request, auth).getId();
    }

    private EncounterResponse savedEncounter() {
        return encounterService.getEncounterById(encounter.getId(), null, auth);
    }

    private Long instanceIdOf(Long runId) {
        return encounterRunService.getRun(runId, auth).getAdversaries().getFirst().getId();
    }

    private Authentication authFor(CustomUserDetails userDetails) {
        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }
}
