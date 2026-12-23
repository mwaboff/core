package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.AddEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.request.AddEncounterRunConditionRequest;
import com.aboff.core.model.dto.dh.request.CreateEncounterRunRequest;
import com.aboff.core.model.dto.dh.request.UpdateEncounterRunAdversaryRequest;
import com.aboff.core.model.dto.dh.response.EncounterRunResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Adversary;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.Condition;
import com.aboff.core.model.entity.dh.Encounter;
import com.aboff.core.model.entity.dh.EncounterAdversary;
import com.aboff.core.model.entity.dh.EncounterRun;
import com.aboff.core.model.entity.dh.EncounterRunAdversary;
import com.aboff.core.model.entity.dh.EncounterRunAdversaryCondition;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.EncounterRunStatus;
import com.aboff.core.repository.dh.AdversaryRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.ConditionRepository;
import com.aboff.core.repository.dh.EncounterRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryConditionRepository;
import com.aboff.core.repository.dh.EncounterRunAdversaryRepository;
import com.aboff.core.repository.dh.EncounterRunRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.service.RoleHierarchyService;
import com.aboff.core.util.PlainTextUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Service for running a fight: starting a run from a saved {@link Encounter}, tracking
 * per-instance live state, and completing or discarding it.
 * <p>
 * <strong>Snapshotting.</strong> {@link #startRun} copies the encounter's adversary instances
 * into {@link EncounterRunAdversary} rows, and its environment, party size and extra-damage flag. From
 * that point the run is independent of the source encounter -- editing the saved encounter mid-fight
 * has no effect on a run already in progress.
 * Only {@link #resetRun} copies them again. {@link #addRunAdversary} and {@link #removeRunAdversary}
 * change which adversaries a run holds, without touching the encounter.
 * </p>
 * <p>
 * <strong>One fight per encounter.</strong> An encounter has at most one active run in a campaign,
 * and at most one per user outside campaigns. {@link #startRun} returns the active run if there is
 * one, and {@link #reopenRun} refuses to make a second. Different encounters are never limited.
 * </p>
 * <p>
 * <strong>Authorization.</strong> A run is visible and mutable to the user who started it, plus
 * -- only when it is tagged to a campaign -- anyone {@link CampaignService#hasGameMasterAccess}
 * approves for that campaign, plus any MODERATOR/ADMIN/OWNER regardless of campaign tag. This is
 * a single rule with no "GM mode" branch: for a standalone run (no campaign) it collapses to
 * owner-or-moderator-only, which is exactly what lets a user with no campaign at all start and
 * play a run. GM access itself is never reimplemented here -- it is delegated to
 * {@link CampaignService#hasGameMasterAccess}, the application's single definition of "is a GM".
 * </p>
 * <p>
 * <strong>Concurrency.</strong> A run has no version to check, unlike a campaign's GM notes.
 * {@link #updateRunAdversary} follows the same convention as {@code CountdownService#updateCountdownValue}
 * and {@code CampaignService#updateFear}: absolute values, not deltas, so two GMs (or two open
 * tabs) resolve to last-write-wins instead of compounding a lost update. It locks the adversary's
 * row, as {@link #addCondition} and {@link #removeCondition} do, so that different changes to one
 * adversary all stay. Everything that starts, ends or restarts a run, adds or removes its adversaries,
 * or ends the GM turn takes turns on the encounter's row instead: see
 * {@link #loadRunForLifecycleChange}.
 * </p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EncounterRunService {

    private final EncounterRunRepository encounterRunRepository;
    private final EncounterRunAdversaryRepository encounterRunAdversaryRepository;
    private final EncounterRepository encounterRepository;
    private final CampaignRepository campaignRepository;
    private final AdversaryRepository adversaryRepository;
    private final ConditionRepository conditionRepository;
    private final EncounterRunAdversaryConditionRepository runConditionRepository;
    private final EncounterService encounterService;
    private final CampaignService campaignService;
    private final AdversaryService adversaryService;
    private final RoleHierarchyService roleHierarchyService;
    private final EncounterRunResponseMapper responseMapper;
    private final AuditLogger auditLogger;

    /**
     * Starts a run of an encounter, or returns the active run it already has.
     * <p>
     * In a campaign, that is the encounter's active run there, whoever started it. If there is
     * none, the caller's own active standalone run joins the campaign. Without a campaign, it is
     * the caller's own active standalone run. Only when none of these exists does a new run start,
     * as a snapshot of the encounter's current adversary instances. If older data holds several
     * active runs in one place, the newest is returned; the others stay in the run list.
     * </p>
     * <p>
     * Requires that the caller can view the source encounter -- the same rule
     * {@link EncounterService} already enforces for reads, delegated to rather than
     * reimplemented -- and, when {@code campaignId} is given, game master access to that campaign.
     * Starting a run never requires a campaign.
     * </p>
     *
     * @param encounterId The encounter to run
     * @param request The start request, whose {@code campaignId} is optional
     * @param auth The authentication object containing the current user
     * @return The new or already active run, with adversary stat blocks expanded
     * @throws EntityNotFoundException if the encounter is not found or the caller cannot view it,
     *                                 or if the campaign is provided but not found
     * @throws InsufficientPermissionsException if the caller is not a game master of the campaign
     * @throws IllegalStateException if the target campaign has ended
     */
    @Transactional
    public EncounterRunResponse startRun(Long encounterId, CreateEncounterRunRequest request, Authentication auth) {
        Encounter encounter = encounterRepository.findActiveByIdForUpdate(encounterId)
                .orElseThrow(() -> new EntityNotFoundException("Encounter not found with id: " + encounterId));
        encounterService.validateViewPermission(encounter, auth);

        Long campaignId = request != null ? request.getCampaignId() : null;
        Campaign campaign = null;
        if (campaignId != null) {
            campaign = loadCampaignAsGameMaster(campaignId, auth, "start an encounter run for");
            campaignService.validateNotEnded(campaign, "start an encounter run for");
        }

        User caller = ((CustomUserDetails) auth.getPrincipal()).getUser();
        List<EncounterRun> activeRuns = findActiveRuns(encounterId, campaign, caller);
        if (!activeRuns.isEmpty()) {
            return responseMapper.toResponse(activeRuns.getFirst());
        }

        if (campaign != null) {
            List<EncounterRun> standaloneRuns = findActiveRuns(encounterId, null, caller);
            if (!standaloneRuns.isEmpty()) {
                return responseMapper.toResponse(moveIntoCampaign(standaloneRuns.getFirst(), campaign, auth));
            }
        }

        return responseMapper.toResponse(createRun(encounter, campaign, caller, auth));
    }

    /**
     * Finds an encounter's active runs in one place: a campaign, or a user's own standalone runs.
     *
     * @param encounterId The source encounter's ID
     * @param campaign The campaign to look in, or null to look at standalone runs
     * @param startedBy The user whose standalone runs count; not used when a campaign is given
     * @return The active runs, newest first
     */
    private List<EncounterRun> findActiveRuns(Long encounterId, Campaign campaign, User startedBy) {
        return campaign != null
                ? encounterRunRepository.findActiveInCampaign(encounterId, campaign.getId())
                : encounterRunRepository.findActiveStandalone(encounterId, startedBy.getId());
    }

    /**
     * Tags a standalone run to a campaign, so the campaign's game masters can play it too.
     *
     * @param run The standalone run
     * @param campaign The campaign it joins
     * @param auth The authentication object containing the current user
     * @return The tagged run
     */
    private EncounterRun moveIntoCampaign(EncounterRun run, Campaign campaign, Authentication auth) {
        run.setCampaign(campaign);
        EncounterRun saved = encounterRunRepository.save(run);

        auditLogger.log(AuditAction.ENCOUNTER_RUN_JOINED_CAMPAIGN,
                AuditContext.forUser(auth).withCampaignId(campaign.getId()).build(),
                "run_id: " + run.getId());

        return saved;
    }

    /**
     * Creates a new active run with a snapshot of the encounter's adversary instances.
     *
     * @param encounter The encounter to run
     * @param campaign The campaign to tag the run to, or null for a standalone run
     * @param startedBy The user starting the run
     * @param auth The authentication object containing the current user
     * @return The saved run
     */
    private EncounterRun createRun(Encounter encounter, Campaign campaign, User startedBy, Authentication auth) {
        EncounterRun run = EncounterRun.builder()
                .encounter(encounter)
                .campaign(campaign)
                .startedBy(startedBy)
                .status(EncounterRunStatus.ACTIVE)
                .startedAt(LocalDateTime.now())
                .encounterRunAdversaries(new ArrayList<>())
                .build();
        copyFromEncounter(run);

        EncounterRun saved = encounterRunRepository.save(run);
        log.info("Started encounter run {} from encounter {} ({} adversaries)",
                saved.getId(), encounter.getId(), saved.getEncounterRunAdversaries().size());

        auditLogger.log(AuditAction.ENCOUNTER_RUN_STARTED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(saved)).build(),
                String.format("run_id: %d from encounter_id: %d (%d adversaries)",
                        saved.getId(), encounter.getId(), saved.getEncounterRunAdversaries().size()));

        return saved;
    }

    /**
     * Copies into a run what it takes from its source encounter: the environment, the party size,
     * the extra-damage flag and the adversary instances, with nothing marked. Start and reset share
     * this, and a run reads none of them from its encounter at any other time.
     *
     * @param run The run to copy into
     */
    private void copyFromEncounter(EncounterRun run) {
        Encounter encounter = run.getEncounter();
        run.setEnvironment(encounter.getEnvironment());
        run.setPartySize(encounter.getPartySize());
        run.setAdjustmentBonusDamage(encounter.getAdjustmentBonusDamage());
        encounter.getEncounterAdversaries().stream()
                .sorted(Comparator.comparing(EncounterAdversary::getDisplayOrder))
                .forEach(template -> addInstance(run, template.getAdversary(), template.getLabel(),
                        template.getTierOverride(), template.getDisplayOrder()));
    }

    /**
     * Adds one adversary instance to a run, with nothing marked.
     *
     * @param run The run
     * @param adversary The catalog adversary
     * @param label The GM's nickname for this instance, or null
     * @param tierOverride The tier to retier it to, or null
     * @param displayOrder Its place in the run's list
     */
    private void addInstance(
            EncounterRun run, Adversary adversary, String label, Integer tierOverride, int displayOrder) {
        run.getEncounterRunAdversaries().add(EncounterRunAdversary.builder()
                .encounterRun(run)
                .adversary(adversary)
                .label(label)
                .tierOverride(tierOverride)
                .displayOrder(displayOrder)
                .build());
    }

    /**
     * Retrieves a single run, with every instance's full adversary stat block expanded.
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @return The run
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     */
    @Transactional(readOnly = true)
    public EncounterRunResponse getRun(Long runId, Authentication auth) {
        EncounterRun run = loadRun(runId);
        validateRunAccess(run, auth, "view");

        return responseMapper.toResponse(run);
    }

    /**
     * Lists the runs visible to the caller.
     * <p>
     * Omitting {@code campaignId} lists the caller's own runs (the standalone page's "resume"
     * list). Providing it lists that campaign's tagged runs (the GM screen panel), which
     * requires game master-level access to that campaign -- an unrelated user cannot discover a
     * campaign's runs just by guessing its ID. Runs of deleted encounters are left out.
     * </p>
     *
     * @param status Optional status filter
     * @param campaignId Optional campaign filter; when present, switches from "my runs" to
     *                    "that campaign's runs"
     * @param auth The authentication object containing the current user
     * @return The matching runs, newest first, with adversary stat blocks unexpanded
     * @throws EntityNotFoundException if {@code campaignId} is provided but not found
     * @throws InsufficientPermissionsException if the caller lacks game master access to
     *                                          {@code campaignId}
     */
    @Transactional(readOnly = true)
    public List<EncounterRunResponse> listRuns(EncounterRunStatus status, Long campaignId, Authentication auth) {
        List<EncounterRun> runs;

        if (campaignId != null) {
            loadCampaignAsGameMaster(campaignId, auth, "view encounter runs for");
            runs = encounterRunRepository.findByCampaignIdAndOptionalStatus(campaignId, status);
        } else {
            CustomUserDetails userDetails = (CustomUserDetails) auth.getPrincipal();
            runs = encounterRunRepository.findByStartedByIdAndOptionalStatus(userDetails.getUserId(), status);
        }

        return responseMapper.toListResponses(runs);
    }

    /**
     * Updates a single adversary instance's live state within a run: marked HP/Stress, tokens,
     * spotlights taken, defeated, and/or note. Every provided field is an absolute value, not a
     * delta -- see the class javadoc on concurrency.
     * <p>
     * {@code hitPointsMarked} and {@code stressMarked} are clamped to the adversary's
     * {@code hitPointMax}/{@code stressMax} rather than rejected outright, since a GM firing off
     * several clicks in a row should not see an error for briefly overshooting. {@code tokens}
     * (Daggerheart Core ch. 4, "Adversary Tokens") has no such ceiling -- a Pool can hold any
     * number -- so it is only floored at zero, never clamped to a max.
     * </p>
     *
     * @param runId The run ID
     * @param instanceId The run adversary instance ID to update
     * @param request The fields to update; a null field is left unchanged
     * @param auth The authentication object containing the current user
     * @return The updated run, with adversary stat blocks expanded
     * @throws EntityNotFoundException if the run or instance is not found, or the instance does
     *                                 not belong to the run
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is already completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse updateRunAdversary(
            Long runId, Long instanceId, UpdateEncounterRunAdversaryRequest request, Authentication auth) {

        EncounterRunAdversary instance = lockRunAdversary(runId, instanceId, auth);
        EncounterRun run = instance.getEncounterRun();
        Adversary adversary = instance.getAdversary();
        if (request.getHitPointsMarked() != null) {
            instance.setHitPointsMarked(clamp(request.getHitPointsMarked(), 0, adversary.getHitPointMax()));
        }
        if (request.getStressMarked() != null) {
            instance.setStressMarked(clamp(request.getStressMarked(), 0, adversary.getStressMax()));
        }
        if (request.getTokens() != null) {
            // No ceiling to clamp against -- only floor at zero, same as the @Min(0) validation
            // on the request, kept here too since the service is called directly in tests and by
            // any future caller that bypasses bean validation.
            instance.setTokens(Math.max(0, request.getTokens()));
        }
        if (request.getSpotlightsTaken() != null) {
            instance.setSpotlightsTaken(Math.max(0, request.getSpotlightsTaken()));
        }
        if (request.getIsDefeated() != null) {
            instance.setIsDefeated(request.getIsDefeated());
        }
        if (request.getNote() != null) {
            instance.setNote(PlainTextUtil.tidy(request.getNote()));
        }

        encounterRunAdversaryRepository.save(instance);

        auditLogger.log(AuditAction.ENCOUNTER_RUN_ADVERSARY_UPDATED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                String.format("run_id: %d instance_id: %d (hp: %d/%d, stress: %d/%d, tokens: %d, "
                                + "spotlights: %d, defeated: %b)",
                        runId, instanceId, instance.getHitPointsMarked(), adversary.getHitPointMax(),
                        instance.getStressMarked(), adversary.getStressMax(), instance.getTokens(),
                        instance.getSpotlightsTaken(), instance.getIsDefeated()));

        return responseMapper.toResponse(run);
    }

    /**
     * Ends the GM turn: no adversary in the fight counts as spotlighted any more.
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @return The updated run, with stat blocks expanded
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse endGameMasterTurn(Long runId, Authentication auth) {
        EncounterRun run = loadRunInPlay(runId, auth, "end the GM turn of");
        encounterRunAdversaryRepository.findByRunIdForUpdate(runId)
                .forEach(instance -> instance.setSpotlightsTaken(0));

        auditLogger.log(AuditAction.ENCOUNTER_RUN_GM_TURN_ENDED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                "run_id: " + runId);

        return responseMapper.toResponse(run);
    }

    /**
     * Puts a condition on an adversary in a fight. One that is already on it, by name, is not added
     * again, because a condition does not stack.
     *
     * @param runId The run ID
     * @param instanceId The run adversary instance ID
     * @param request The catalogue condition or the name
     * @param auth The authentication object containing the current user
     * @return The updated run, with stat blocks expanded
     * @throws EntityNotFoundException if the run or condition is not found, or the instance is not
     *                                 in the run
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse addCondition(
            Long runId, Long instanceId, AddEncounterRunConditionRequest request, Authentication auth) {

        EncounterRunAdversary instance = lockRunAdversary(runId, instanceId, auth);
        EncounterRunAdversaryCondition added =
                EncounterRunAdversaryCondition.builder().encounterRunAdversary(instance).build();
        if (request.getConditionId() != null) {
            added.setCondition(findCondition(request.getConditionId()));
        } else {
            added.setName(PlainTextUtil.tidy(request.getName()).strip());
        }

        boolean alreadyThere = runConditionRepository.findByEncounterRunAdversaryId(instanceId).stream()
                .anyMatch(existing -> existing.displayName().equalsIgnoreCase(added.displayName()));
        if (!alreadyThere) {
            runConditionRepository.save(added);
            auditLogger.log(AuditAction.ENCOUNTER_RUN_ADVERSARY_UPDATED,
                    AuditContext.forUser(auth).withCampaignId(campaignIdOf(instance.getEncounterRun())).build(),
                    String.format("run_id: %d instance_id: %d condition added", runId, instanceId));
        }

        return responseMapper.toResponse(instance.getEncounterRun());
    }

    /**
     * Takes a condition off an adversary in a fight. If it is already gone, nothing changes.
     *
     * @param runId The run ID
     * @param instanceId The run adversary instance ID
     * @param runConditionId The ID of the condition on that adversary, not its catalogue ID
     * @param auth The authentication object containing the current user
     * @return The updated run, with stat blocks expanded
     * @throws EntityNotFoundException if the run is not found, or the instance is not in the run
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse removeCondition(
            Long runId, Long instanceId, Long runConditionId, Authentication auth) {

        EncounterRunAdversary instance = lockRunAdversary(runId, instanceId, auth);
        if (runConditionRepository.deleteByIdAndEncounterRunAdversaryId(runConditionId, instanceId) > 0) {
            auditLogger.log(AuditAction.ENCOUNTER_RUN_ADVERSARY_UPDATED,
                    AuditContext.forUser(auth).withCampaignId(campaignIdOf(instance.getEncounterRun())).build(),
                    String.format("run_id: %d instance_id: %d condition removed", runId, instanceId));
        }

        return responseMapper.toResponse(instance.getEncounterRun());
    }

    /**
     * Looks up a condition in the catalogue.
     *
     * @param conditionId The condition ID
     * @return The condition
     * @throws EntityNotFoundException if there is none with that ID, or it was deleted
     */
    private Condition findCondition(Long conditionId) {
        return conditionRepository.findByIdAndDeletedAtIsNull(conditionId)
                .orElseThrow(() -> new EntityNotFoundException("Condition not found with id: " + conditionId));
    }

    /**
     * Adds reinforcements to a fight already started, after the adversaries already in it. The
     * saved encounter is not changed, so {@link #resetRun} takes them out again.
     *
     * @param runId The run ID
     * @param request The adversary to add, and how many
     * @param auth The authentication object containing the current user
     * @return The updated run, with adversary stat blocks expanded
     * @throws EntityNotFoundException if the run or adversary is not found, or the caller cannot
     *                                 view the adversary
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse addRunAdversary(
            Long runId, AddEncounterRunAdversaryRequest request, Authentication auth) {

        EncounterRun run = loadRunInPlay(runId, auth, "add adversaries to");
        Adversary adversary = adversaryRepository.findByIdAndDeletedAtIsNull(request.getAdversaryId())
                .orElseThrow(() -> new EntityNotFoundException(
                        "Adversary not found with id: " + request.getAdversaryId()));
        adversaryService.validateViewPermission(adversary, auth);

        int count = request.getCount() != null ? request.getCount() : 1;
        int first = run.getEncounterRunAdversaries().stream()
                .mapToInt(EncounterRunAdversary::getDisplayOrder)
                .max()
                .orElse(-1) + 1;
        for (int i = 0; i < count; i++) {
            addInstance(run, adversary, request.getLabel(), request.getTierOverride(), first + i);
        }
        encounterRunRepository.flush();

        auditLogger.log(AuditAction.ENCOUNTER_RUN_ADVERSARY_ADDED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                String.format("run_id: %d adversary_id: %d count: %d", runId, adversary.getId(), count));

        return responseMapper.toResponse(run);
    }

    /**
     * Takes one adversary instance out of a fight, with its marks. The saved encounter is not
     * changed, so {@link #resetRun} brings back an instance that came from it. A run may be left
     * with no adversaries.
     *
     * @param runId The run ID
     * @param instanceId The run adversary instance ID to remove
     * @param auth The authentication object containing the current user
     * @return The updated run, with adversary stat blocks expanded
     * @throws EntityNotFoundException if the run or instance is not found, or the instance does
     *                                 not belong to the run
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse removeRunAdversary(Long runId, Long instanceId, Authentication auth) {
        EncounterRun run = loadRunInPlay(runId, auth, "remove adversaries from");
        if (!run.getEncounterRunAdversaries().removeIf(instance -> instance.getId().equals(instanceId))) {
            throw new EntityNotFoundException(
                    "Encounter run adversary not found with id: " + instanceId + " in run: " + runId);
        }
        encounterRunRepository.flush();

        auditLogger.log(AuditAction.ENCOUNTER_RUN_ADVERSARY_REMOVED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                String.format("run_id: %d instance_id: %d", runId, instanceId));

        return responseMapper.toResponse(run);
    }

    /**
     * Marks a run complete.
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @return The completed run
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is already completed, or its campaign has ended
     */
    @Transactional
    public EncounterRunResponse completeRun(Long runId, Authentication auth) {
        EncounterRun run = loadRunForLifecycleChange(runId);
        validateRunAccess(run, auth, "complete");

        if (run.getStatus() == EncounterRunStatus.COMPLETED) {
            throw new IllegalStateException("Encounter run is already completed");
        }
        if (run.getCampaign() != null) {
            campaignService.validateNotEnded(run.getCampaign(), "complete encounter runs for");
        }

        run.setStatus(EncounterRunStatus.COMPLETED);
        run.setEndedAt(LocalDateTime.now());
        EncounterRun updated = encounterRunRepository.save(run);

        auditLogger.log(AuditAction.ENCOUNTER_RUN_COMPLETED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                "run_id: " + runId);

        return responseMapper.toResponse(updated);
    }

    /**
     * Makes a completed run active again, with everything as it was left.
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @return The reopened run
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is still active, its campaign has ended, its
     *                               encounter was deleted, or that encounter already has another
     *                               active run in the same place
     */
    @Transactional
    public EncounterRunResponse reopenRun(Long runId, Authentication auth) {
        EncounterRun run = loadRunForLifecycleChange(runId);
        validateRunAccess(run, auth, "reopen");

        if (run.getStatus() == EncounterRunStatus.ACTIVE) {
            throw new IllegalStateException("Encounter run is already active");
        }
        validateEncounterNotDeleted(run, "reopen");
        if (run.getCampaign() != null) {
            campaignService.validateNotEnded(run.getCampaign(), "reopen encounter runs for");
        }
        if (!findActiveRuns(run.getEncounter().getId(), run.getCampaign(), run.getStartedBy()).isEmpty()) {
            throw new IllegalStateException("Cannot reopen an encounter run while its encounter has another active run");
        }

        run.setStatus(EncounterRunStatus.ACTIVE);
        run.setEndedAt(null);
        EncounterRun updated = encounterRunRepository.save(run);

        auditLogger.log(AuditAction.ENCOUNTER_RUN_REOPENED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                "run_id: " + runId);

        return responseMapper.toResponse(updated);
    }

    /**
     * Starts an active run over in place: it keeps its ID, starter and campaign, and its
     * adversaries are copied again from the encounter as it is saved now.
     * <p>
     * Needs only access to the run, not to the encounter, so that a campaign's game masters can
     * restart a fight that came from another game master's private encounter.
     * </p>
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @return The reset run
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, its campaign has ended, or its
     *                               encounter was deleted
     */
    @Transactional
    public EncounterRunResponse resetRun(Long runId, Authentication auth) {
        EncounterRun run = loadRunForLifecycleChange(runId);
        validateRunAccess(run, auth, "reset");

        if (run.getStatus() == EncounterRunStatus.COMPLETED) {
            throw new IllegalStateException("Cannot reset a completed encounter run");
        }
        validateEncounterNotDeleted(run, "reset");
        if (run.getCampaign() != null) {
            campaignService.validateNotEnded(run.getCampaign(), "reset encounter runs for");
        }

        run.getEncounterRunAdversaries().clear();
        copyFromEncounter(run);
        run.setStartedAt(LocalDateTime.now());
        encounterRunRepository.flush();

        auditLogger.log(AuditAction.ENCOUNTER_RUN_RESET,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                String.format("run_id: %d (%d adversaries)", runId, run.getEncounterRunAdversaries().size()));

        return responseMapper.toResponse(run);
    }

    /**
     * Permanently discards a run.
     * <p>
     * Unlike {@link #updateRunAdversary} and {@link #completeRun}, this does not check
     * {@link CampaignService#validateNotEnded} -- discarding is cleanup, not play, matching
     * {@code CampaignService#removeCharacterSheet}'s and {@code CountdownService#deleteCountdown}'s
     * treatment of deletion as always allowed.
     * </p>
     *
     * @param runId The run ID to discard
     * @param auth The authentication object containing the current user
     * @throws EntityNotFoundException if the run is not found
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     */
    @Transactional
    public void deleteRun(Long runId, Authentication auth) {
        EncounterRun run = loadRunForLifecycleChange(runId);
        validateRunAccess(run, auth, "discard");

        encounterRunRepository.delete(run);

        auditLogger.log(AuditAction.ENCOUNTER_RUN_DELETED,
                AuditContext.forUser(auth).withCampaignId(campaignIdOf(run)).build(),
                "run_id: " + runId);
    }

    /**
     * Loads a run or fails.
     *
     * @param runId The run ID
     * @return The run
     * @throws EntityNotFoundException if no run has that ID
     */
    private EncounterRun loadRun(Long runId) {
        return encounterRunRepository.findById(runId)
                .orElseThrow(() -> new EntityNotFoundException("Encounter run not found with id: " + runId));
    }

    /**
     * Loads one adversary of a run in order to change its state, and locks it until the transaction
     * ends, so that saves to one adversary take turns and none undoes another.
     *
     * @param runId The run ID
     * @param instanceId The run adversary instance ID
     * @param auth The authentication object containing the current user
     * @return The adversary
     * @throws EntityNotFoundException if the run is not found, or the instance is not in it
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    private EncounterRunAdversary lockRunAdversary(Long runId, Long instanceId, Authentication auth) {
        EncounterRun run = loadRun(runId);
        validateRunAccess(run, auth, "update");

        if (run.getStatus() == EncounterRunStatus.COMPLETED) {
            throw new IllegalStateException("Cannot update adversaries in a completed encounter run");
        }
        if (run.getCampaign() != null) {
            campaignService.validateNotEnded(run.getCampaign(), "update encounter run adversaries for");
        }

        // Nothing above may load the run's adversaries: see findByIdForUpdate.
        EncounterRunAdversary instance = encounterRunAdversaryRepository.findByIdForUpdate(instanceId)
                .orElseThrow(() -> new EntityNotFoundException("Encounter run adversary not found with id: " + instanceId));
        if (!instance.getEncounterRun().getId().equals(runId)) {
            throw new EntityNotFoundException(
                    "Encounter run adversary not found with id: " + instanceId + " in run: " + runId);
        }
        return instance;
    }

    /**
     * Loads a run in order to end, reopen, reset or discard it, to add or remove adversaries, or to
     * end the GM turn, once no other request is starting or changing a run of the same encounter.
     * <p>
     * It locks the encounter before it loads the run. In the other order, the run could already be
     * out of date by the time the lock is granted.
     * </p>
     *
     * @param runId The run ID
     * @return The run
     * @throws EntityNotFoundException if no run has that ID
     */
    private EncounterRun loadRunForLifecycleChange(Long runId) {
        encounterRunRepository.findEncounterIdByRunId(runId).ifPresent(encounterRepository::findActiveByIdForUpdate);
        return loadRun(runId);
    }

    /**
     * Loads a run in order to change several of its adversaries, or which ones are in it. Only a
     * fight still in play allows that.
     *
     * @param runId The run ID
     * @param auth The authentication object containing the current user
     * @param operation The operation being performed, for the error message
     * @return The run
     * @throws EntityNotFoundException if no run has that ID
     * @throws InsufficientPermissionsException if the caller lacks access to the run
     * @throws IllegalStateException if the run is completed, or its campaign has ended
     */
    private EncounterRun loadRunInPlay(Long runId, Authentication auth, String operation) {
        EncounterRun run = loadRunForLifecycleChange(runId);
        validateRunAccess(run, auth, operation);

        if (run.getStatus() == EncounterRunStatus.COMPLETED) {
            throw new IllegalStateException("Cannot " + operation + " a completed encounter run");
        }
        if (run.getCampaign() != null) {
            campaignService.validateNotEnded(run.getCampaign(), operation + " an encounter run of");
        }
        return run;
    }

    /**
     * Loads a campaign and checks that the caller is one of its game masters.
     *
     * @param campaignId The campaign ID
     * @param auth The authentication object containing the current user
     * @param operation The operation being performed, for the error message
     * @return The campaign
     * @throws EntityNotFoundException if the campaign is not found
     * @throws InsufficientPermissionsException if the caller lacks game master access
     */
    private Campaign loadCampaignAsGameMaster(Long campaignId, Authentication auth, String operation) {
        Campaign campaign = campaignRepository.findActiveById(campaignId)
                .orElseThrow(() -> new EntityNotFoundException("Campaign not found with id: " + campaignId));
        campaignService.validateGameMasterAccess(campaign, auth, operation);
        return campaign;
    }

    /**
     * Validates that a run's source encounter still exists.
     *
     * @param run The run
     * @param operation The operation being performed, for the error message
     * @throws IllegalStateException if the encounter was deleted
     */
    private void validateEncounterNotDeleted(EncounterRun run, String operation) {
        if (run.getEncounter().isDeleted()) {
            throw new IllegalStateException("Cannot " + operation + " a run of a deleted encounter");
        }
    }

    /**
     * Validates that the caller has access to view or mutate a run, throwing if not.
     *
     * @param run The run being accessed
     * @param auth The authentication object containing the current user
     * @param operation The operation being performed, for the error message
     * @throws InsufficientPermissionsException if the caller lacks access
     */
    private void validateRunAccess(EncounterRun run, Authentication auth, String operation) {
        if (!hasRunAccess(run, auth)) {
            throw new InsufficientPermissionsException("You do not have permission to " + operation + " this encounter run");
        }
    }

    /**
     * Determines, without throwing, whether the caller may view or mutate a run.
     * <p>
     * A run is accessible to the user who started it, to any MODERATOR/ADMIN/OWNER regardless
     * of campaign tag, and -- only when the run is tagged to a campaign -- to that campaign's
     * game masters via {@link CampaignService#hasGameMasterAccess}. For a standalone run (no
     * campaign) this collapses to owner-or-moderator-only, which is what lets a user with no
     * campaign at all start and play a run.
     * </p>
     *
     * @param run The run to check access against
     * @param auth The authentication object containing the current user, may be null
     * @return true if the caller may view or mutate the run
     */
    private boolean hasRunAccess(EncounterRun run, Authentication auth) {
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails userDetails)) {
            return false;
        }

        if (run.getStartedBy().getId().equals(userDetails.getUserId())) {
            return true;
        }
        if (roleHierarchyService.hasModeratorOrHigher(userDetails)) {
            return true;
        }
        return run.getCampaign() != null && campaignService.hasGameMasterAccess(run.getCampaign(), auth);
    }

    /**
     * Clamps a value to the inclusive range {@code [min, max]}.
     *
     * @param value The value to clamp
     * @param min The inclusive lower bound
     * @param max The inclusive upper bound
     * @return {@code value}, or the nearer bound if it falls outside {@code [min, max]}
     */
    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    /**
     * Extracts a run's campaign ID for audit context, or null for a standalone run.
     *
     * @param run The run
     * @return The campaign ID, or null
     */
    private Long campaignIdOf(EncounterRun run) {
        return run.getCampaign() != null ? run.getCampaign().getId() : null;
    }
}
