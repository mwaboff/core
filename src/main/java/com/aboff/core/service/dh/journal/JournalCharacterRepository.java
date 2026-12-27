package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.dh.Campaign;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Reads the few things the journal shows about a campaign's player characters, without loading their
 * sheets.
 */
interface JournalCharacterRepository extends Repository<Campaign, Long> {

    /** A player character. */
    record CharacterRow(Long sheetId, String name, Integer level) {
    }

    /** An NPC, or the name of one card or class of a player character. */
    record NameRow(Long sheetId, String name) {
    }

    /** The name of a player character and whose it is. */
    record OwnerRow(Long ownerId, String name) {
    }

    /**
     * Finds the player characters of a campaign.
     *
     * @param campaignId the ID of the campaign
     * @return the characters by name, ignoring case
     */
    @Query("SELECT s.id, s.name, s.level FROM Campaign c JOIN c.playerCharacters s "
            + "WHERE c.id = :campaignId AND s.deletedAt IS NULL ORDER BY LOWER(s.name), s.id")
    List<CharacterRow> findCharacters(@Param("campaignId") Long campaignId);

    /**
     * Finds the NPCs of a campaign, which only those who run it may learn of.
     *
     * @param campaignId the ID of the campaign
     * @return the NPCs by name, ignoring case
     */
    @Query("SELECT s.id, s.name FROM Campaign c JOIN c.nonPlayerCharacters s "
            + "WHERE c.id = :campaignId AND s.deletedAt IS NULL ORDER BY LOWER(s.name), s.id")
    List<NameRow> findNpcs(@Param("campaignId") Long campaignId);

    /**
     * Finds out who plays whom.
     *
     * @param campaignId the ID of the campaign
     * @return one row for each player character, by the character's name, ignoring case
     */
    @Query("SELECT s.owner.id, s.name FROM Campaign c JOIN c.playerCharacters s "
            + "WHERE c.id = :campaignId AND s.deletedAt IS NULL ORDER BY LOWER(s.name), s.id")
    List<OwnerRow> findOwners(@Param("campaignId") Long campaignId);

    /**
     * Finds the ancestries of a campaign's player characters.
     *
     * @param campaignId the ID of the campaign
     * @return one row for each ancestry of each character, by name
     */
    @Query("SELECT s.id, card.name FROM Campaign c JOIN c.playerCharacters s "
            + "JOIN s.ancestryCards card WHERE c.id = :campaignId ORDER BY card.name")
    List<NameRow> findAncestries(@Param("campaignId") Long campaignId);

    /**
     * Finds the communities of a campaign's player characters.
     *
     * @param campaignId the ID of the campaign
     * @return one row for each community of each character, by name
     */
    @Query("SELECT s.id, card.name FROM Campaign c JOIN c.playerCharacters s "
            + "JOIN s.communityCards card WHERE c.id = :campaignId ORDER BY card.name")
    List<NameRow> findCommunities(@Param("campaignId") Long campaignId);

    /**
     * Finds the classes of a campaign's player characters.
     *
     * @param campaignId the ID of the campaign
     * @return one row for each class of each character, by name
     */
    @Query("SELECT DISTINCT s.id, cls.name FROM Campaign c JOIN c.playerCharacters s "
            + "JOIN s.subclassCards card JOIN card.subclassPath path JOIN path.associatedClass cls "
            + "WHERE c.id = :campaignId ORDER BY cls.name")
    List<NameRow> findClasses(@Param("campaignId") Long campaignId);
}
