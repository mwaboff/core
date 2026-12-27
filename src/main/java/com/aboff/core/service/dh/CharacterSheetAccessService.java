package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.RoleHierarchyService;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * Decides who may see and who may change a character sheet, and with it everything that belongs to the
 * sheet, such as its companions, Experiences and conditions.
 * <p>
 * Every signed-in user may see a sheet, unless it is an NPC of a campaign. An NPC is there for its
 * owner, for those who run the campaign, and for users with MODERATOR/ADMIN/OWNER role. For anyone
 * else it does not exist.
 * </p>
 * <p>
 * An ended or deleted campaign keeps its NPCs. If one is submitted to another campaign, whoever runs that
 * campaign may see it as well, and once it is played there it is a player character like any other.
 * </p>
 * <p>
 * Its owner may change a sheet, and so may users with MODERATOR/ADMIN/OWNER role. Running the campaign is
 * not enough.
 * </p>
 */
@Service
@RequiredArgsConstructor
public class CharacterSheetAccessService {

    private final CampaignRepository campaignRepository;
    private final RoleHierarchyService roleHierarchyService;

    /**
     * Requires that the current user may see a character sheet.
     *
     * @param sheet The character sheet
     * @param auth The authentication object containing the current user, may be null
     * @param notFoundMessage The message for a user who may not see the sheet: the one the caller
     *                        uses for an ID that does not exist
     * @throws EntityNotFoundException if the user may not see the sheet
     */
    public void requireVisible(CharacterSheet sheet, Authentication auth, String notFoundMessage) {
        if (!isVisible(sheet, auth)) {
            throw new EntityNotFoundException(notFoundMessage);
        }
    }

    /**
     * Requires that the current user may change a character sheet. Whoever may not even see it gets the
     * same answer as for an ID that does not exist.
     *
     * @param sheet The character sheet
     * @param auth The authentication object containing the current user, may be null
     * @param forbiddenMessage The message for a user who may see the sheet, but not change it
     * @param notFoundMessage The message for a user who may not see the sheet: the one the caller
     *                        uses for an ID that does not exist
     * @throws EntityNotFoundException if the user may not see the sheet
     * @throws InsufficientPermissionsException if the user may see the sheet, but not change it
     */
    public void requireEditable(
            CharacterSheet sheet, Authentication auth, String forbiddenMessage, String notFoundMessage) {
        if (!canEdit(sheet, auth)) {
            requireVisible(sheet, auth, notFoundMessage);
            throw new InsufficientPermissionsException(forbiddenMessage);
        }
    }

    /**
     * Determines whether the current user may change a character sheet and read its notes.
     *
     * @param sheet The character sheet
     * @param auth The authentication object containing the current user, may be null
     * @return true if the user owns the sheet or has MODERATOR/ADMIN/OWNER role; false without a known user
     */
    public boolean canEdit(CharacterSheet sheet, Authentication auth) {
        return auth != null && auth.getPrincipal() instanceof CustomUserDetails user
                && (sheet.getOwner().getId().equals(user.getUserId()) || roleHierarchyService.hasModeratorOrHigher(user));
    }

    /**
     * Determines whether the current user may see a character sheet.
     *
     * @param sheet The character sheet
     * @param auth The authentication object containing the current user, may be null
     * @return true if the user may see the sheet
     */
    private boolean isVisible(CharacterSheet sheet, Authentication auth) {
        if (canEdit(sheet, auth)) {
            return true;
        }
        CustomUserDetails viewer = auth != null && auth.getPrincipal() instanceof CustomUserDetails userDetails
                ? userDetails : null;

        List<Campaign> npcCampaigns = campaignRepository.findByNonPlayerCharacterId(sheet.getId());
        if (npcCampaigns.isEmpty()) {
            return true;
        }
        if (viewer != null && npcCampaigns.stream().anyMatch(campaign -> campaign.isRunBy(viewer.getUserId()))) {
            return true;
        }
        return campaignRepository.findActiveByCampaignCharacterSheetId(sheet.getId()).stream()
                .filter(campaign -> !campaign.isEnded())
                .anyMatch(campaign -> lists(campaign.getPlayerCharacters(), sheet)
                        || viewer != null && campaign.isRunBy(viewer.getUserId()));
    }

    /**
     * Checks whether a roster lists a character sheet.
     *
     * @param roster The character sheets on the roster
     * @param sheet The character sheet to look for
     * @return true if the sheet is on the roster
     */
    private boolean lists(Collection<CharacterSheet> roster, CharacterSheet sheet) {
        return roster.stream().anyMatch(member -> member.getId().equals(sheet.getId()));
    }
}
