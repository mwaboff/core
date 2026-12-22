package com.aboff.core.service.dh;

import com.aboff.core.model.entity.dh.CharacterAdvancementLog;
import com.aboff.core.model.enums.AdvancementType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Read-only view of every advancement a character has taken, oldest first.
 * <p>
 * Built from the JSON stored in the character's advancement logs. Entries that cannot be read are
 * skipped with a warning, so one damaged log never blocks levelling up.
 * </p>
 */
@Slf4j
final class AdvancementHistory {

    /**
     * One advancement taken at an earlier level-up.
     *
     * @param logId the log entry that recorded it; a higher ID means a later level-up
     * @param tier the tier of the level the character reached
     * @param type the advancement type
     * @param subclassCardId the subclass card gained, or null if the type grants none
     * @param multiclassDomainId the domain chosen when multiclassing; null for other types and for
     *                           multiclasses recorded before the choice was stored
     * @param domainCardId the domain card gained, or null if the type grants none
     */
    record Pick(Long logId, int tier, AdvancementType type, Long subclassCardId, Long multiclassDomainId, Long domainCardId) {
    }

    private final List<Pick> picks;

    AdvancementHistory(List<Pick> picks) {
        this.picks = List.copyOf(picks);
    }

    /**
     * Reads the advancement logs that describe the character as it is now.
     * <p>
     * A sheet's level can be lowered by hand without touching its logs. Logs for levels above the
     * current one are therefore ignored, and where a level was reached more than once only the
     * latest log counts.
     * </p>
     *
     * @param logs the character's logs, ordered by level reached and then oldest first
     * @param currentLevel the character's level now
     * @param objectMapper the mapper used to parse the stored JSON
     * @return the advancements taken, in the order they were applied
     */
    static AdvancementHistory from(List<CharacterAdvancementLog> logs, int currentLevel, ObjectMapper objectMapper) {
        SortedMap<Integer, CharacterAdvancementLog> latestLogByLevel = new TreeMap<>();
        for (CharacterAdvancementLog logEntry : logs) {
            if (logEntry.getToLevel() <= currentLevel) {
                latestLogByLevel.put(logEntry.getToLevel(), logEntry);
            }
        }

        return fromAll(latestLogByLevel.values(), objectMapper);
    }

    /**
     * Reads every given log, including those for levels the character no longer has.
     *
     * @param logs the logs to read
     * @param objectMapper the mapper used to parse the stored JSON
     * @return the advancements taken, in the order of the logs
     */
    static AdvancementHistory fromAll(Collection<CharacterAdvancementLog> logs, ObjectMapper objectMapper) {
        List<Pick> picks = new ArrayList<>();
        for (CharacterAdvancementLog logEntry : logs) {
            try {
                for (JsonNode advancement : objectMapper.readTree(logEntry.getAdvancementData()).path("advancements")) {
                    picks.add(new Pick(
                            logEntry.getId(),
                            logEntry.getTier(),
                            AdvancementType.valueOf(advancement.path("type").asText()),
                            longOrNull(advancement, "subclassCardId"),
                            longOrNull(advancement, "multiclassDomainId"),
                            longOrNull(advancement, "domainCardId")));
                }
            } catch (Exception e) {
                log.warn("Failed to parse advancement data for log {}: {}", logEntry.getId(), e.getMessage());
            }
        }
        return new AdvancementHistory(picks);
    }

    /** Returns every pick of the given type, oldest first. */
    List<Pick> ofType(AdvancementType type) {
        return picks.stream().filter(pick -> pick.type() == type).toList();
    }

    /** Counts how often a type has been taken over the character's whole life. */
    int timesUsed(AdvancementType type) {
        return ofType(type).size();
    }

    /** Counts how often a type has been taken at levels belonging to one tier. */
    int timesUsedInTier(AdvancementType type, int tier) {
        return (int) ofType(type).stream().filter(pick -> pick.tier() == tier).count();
    }

    private static Long longOrNull(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asLong() : null;
    }
}
