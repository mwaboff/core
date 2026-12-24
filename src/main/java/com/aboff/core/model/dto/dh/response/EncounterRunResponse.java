package com.aboff.core.model.dto.dh.response;

import com.aboff.core.model.enums.EncounterRunStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Response DTO for a live run of an encounter.
 * <p>
 * {@code GET /api/dh/encounter-runs/{runId}} always includes the full stat blocks of every instance
 * and of the environment (the GM needs the whole card to play); the list endpoint (
 * {@code GET /api/dh/encounter-runs}) omits them to keep a multi-run listing lightweight.
 * </p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EncounterRunResponse {

    private Long id;

    /** ID of the encounter this run was started from. */
    private Long encounterId;

    /**
     * Name of the encounter this run was started from. A game master cannot read another game
     * master's private encounter, so this is the only way to name that fight. Null when the
     * encounter is licensed content the caller may not view.
     */
    private String encounterName;

    /**
     * ID of the environment (scene stat block) this fight takes place in, or null if it has none.
     * Copied from the encounter when the run started or was last reset.
     */
    private Long environmentId;

    /** Full environment stat block, features included. Not present on the list endpoint. */
    private EnvironmentResponse environment;

    /** ID of the campaign this run is tagged to (null for a standalone run). */
    private Long campaignId;

    /** ID of the user who started this run. */
    private Long startedById;

    private EncounterRunStatus status;

    private LocalDateTime startedAt;

    private LocalDateTime endedAt;

    /**
     * The number of PCs in this fight, copied from the encounter when the run started or was last
     * reset. Null if the GM never set it.
     */
    private Integer partySize;

    /** Whether this fight adds extra damage to every adversary's damage roll. */
    private Boolean adjustmentBonusDamage;

    /** The run's snapshotted, live-tracked adversary instances, in display order. */
    private List<EncounterRunAdversaryResponse> adversaries;

    private LocalDateTime createdAt;

    private LocalDateTime lastModifiedAt;

    /**
     * Nested DTO for a single adversary instance's live state within a run.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class EncounterRunAdversaryResponse {

        private Long id;

        /** ID of the catalog adversary this instance references (always included). */
        private Long adversaryId;

        /** Full adversary stat block. Only present on the single-run GET. */
        private AdversaryResponse adversary;

        /** GM nickname copied from the source instance at run start, e.g. "Archer A". */
        private String label;

        /** Retier target (1-4) copied from the source instance, null if not retiered. */
        private Integer tierOverride;

        /**
         * Derived statistics for the effective tier, computed on read from
         * {@link com.aboff.core.model.dh.ImprovisedTierStatistics}. Only present when
         * {@link #tierOverride} is set.
         */
        private EncounterResponse.RetieredStatisticsResponse retieredStatistics;

        private Integer hitPointsMarked;

        /** The adversary's hit point maximum, for rendering bounds without expanding {@link #adversary}. */
        private Integer hitPointMax;

        private Integer stressMarked;

        /** The adversary's stress maximum, for rendering bounds without expanding {@link #adversary}. */
        private Integer stressMax;

        private Boolean isDefeated;

        private String note;

        /**
         * Tokens placed on this instance's stat block (Daggerheart Core ch. 4, "Adversary
         * Tokens" -- e.g. the {@code Slow} passive, or Hope &amp; Fear's {@code Pool} feature).
         * Always included, on both the single-run and list endpoints -- unlike {@link #adversary},
         * it's cheap and useful at a glance in a run list. Not clamped to any maximum.
         */
        private Integer tokens;

        /** How many times this instance was spotlighted in the current GM turn. */
        private Integer spotlightsTaken;

        /** The conditions on this instance, oldest first; empty if there are none. */
        private List<EncounterRunConditionResponse> conditions;

        private Integer displayOrder;
    }

    /**
     * Nested DTO for a condition on an adversary instance.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class EncounterRunConditionResponse {

        /** Identifies the condition on this instance, to take it off again. */
        private Long id;

        /** ID in the conditions catalogue, or null for a name the GM typed. */
        private Long conditionId;

        /** The name to show. Null if it is licensed content the caller may not view. */
        private String name;
    }
}
