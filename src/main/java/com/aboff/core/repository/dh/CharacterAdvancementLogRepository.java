package com.aboff.core.repository.dh;

import com.aboff.core.model.entity.dh.CharacterAdvancementLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repository for CharacterAdvancementLog entity operations.
 * <p>
 * Provides data access methods for managing character advancement log entries,
 * which track level-up choices for undo support.
 * </p>
 */
@Repository
public interface CharacterAdvancementLogRepository extends JpaRepository<CharacterAdvancementLog, Long> {

    /**
     * Finds the logs of every level-up that brought a character to a given level.
     * <p>
     * There can be more than one if the level was lowered by hand and then gained again.
     * </p>
     *
     * @param characterSheetId the character sheet ID
     * @param toLevel the level reached
     * @return matching logs, newest first
     */
    List<CharacterAdvancementLog> findByCharacterSheetIdAndToLevelOrderByIdDesc(Long characterSheetId, Integer toLevel);

    /**
     * Finds all advancement logs for a character sheet.
     *
     * @param characterSheetId the character sheet ID
     * @return list of all advancement logs
     */
    List<CharacterAdvancementLog> findByCharacterSheetId(Long characterSheetId);

    /**
     * Finds all advancement logs for a character sheet in the order they were applied.
     * <p>
     * Ordering by target level first (then ID) reproduces the sequence of level-ups, which is how
     * acquisition order of multiclass selections is recovered.
     * </p>
     *
     * @param characterSheetId the character sheet ID
     * @return list of all advancement logs, oldest level-up first
     */
    List<CharacterAdvancementLog> findByCharacterSheetIdOrderByToLevelAscIdAsc(Long characterSheetId);
}
