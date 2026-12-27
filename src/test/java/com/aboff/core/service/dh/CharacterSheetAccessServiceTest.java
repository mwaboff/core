package com.aboff.core.service.dh;

import com.aboff.core.exception.InsufficientPermissionsException;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.RoleHierarchyService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Unit tests for {@link CharacterSheetAccessService}.
 */
@ExtendWith(MockitoExtension.class)
class CharacterSheetAccessServiceTest {

    private static final String NOT_FOUND = "CharacterSheet not found with id: 1";
    private static final String FORBIDDEN = "You do not have permission to update this character sheet";

    @Mock
    private CampaignRepository campaignRepository;

    private CharacterSheetAccessService service;

    private final User owner = user(1L, Role.USER);
    private final User gameMaster = user(2L, Role.USER);
    private final User stranger = user(3L, Role.USER);
    private final CharacterSheet sheet = CharacterSheet.builder().id(1L).name("Innkeeper").owner(owner).build();

    @BeforeEach
    void setUp() {
        service = new CharacterSheetAccessService(campaignRepository, new RoleHierarchyService());
    }

    @Test
    void requireVisible_SheetIsNoNpc_AllowsAnyone() {
        inCampaigns();

        assertVisible(as(stranger));
        assertVisible(null);
    }

    @Test
    void requireVisible_Npc_AllowsCreatorAndGameMaster() {
        Campaign campaign = npcCampaign();
        campaign.getGameMasters().add(stranger);
        inCampaigns(campaign);

        assertVisible(as(gameMaster));
        assertVisible(as(stranger));
    }

    @Test
    void requireVisible_OwnerOrModerator_NeedsNoCampaign() {
        assertVisible(as(owner));
        assertVisible(as(user(4L, Role.MODERATOR)));
        assertVisible(as(user(5L, Role.ADMIN)));

        verifyNoInteractions(campaignRepository);
    }

    @Test
    void requireVisible_Npc_IsNotFoundForPlayer() {
        Campaign campaign = npcCampaign();
        campaign.getPlayers().add(stranger);
        inCampaigns(campaign);

        assertNotFound(as(stranger));
    }

    @Test
    void requireVisible_NpcWithoutKnownUser_IsNotFound() {
        inCampaigns(npcCampaign());

        assertNotFound(null);
        assertNotFound(new UsernamePasswordAuthenticationToken("someone", null));
    }

    @Test
    void requireVisible_FormerNpcPlayedElsewhere_AllowsAnyone() {
        Campaign earlier = npcCampaign();
        earlier.endCampaign();
        Campaign current = Campaign.builder().id(11L).creator(user(6L, Role.USER))
                .playerCharacters(Set.of(sheet)).build();
        inCampaigns(earlier, current);

        assertVisible(as(stranger));
    }

    @Test
    void canEdit_OwnerOrModerator_WhateverTheCampaign() {
        assertThat(service.canEdit(sheet, as(owner))).isTrue();
        assertThat(service.canEdit(sheet, as(user(4L, Role.MODERATOR)))).isTrue();
        assertThat(service.canEdit(sheet, as(stranger))).isFalse();
        assertThat(service.canEdit(sheet, null)).isFalse();
        assertThat(service.canEdit(sheet, new UsernamePasswordAuthenticationToken("someone", null))).isFalse();

        verifyNoInteractions(campaignRepository);
    }

    @Test
    void requireEditable_OwnerOrModerator_IsAllowed() {
        assertThatCode(() -> requireEditable(as(owner))).doesNotThrowAnyException();
        assertThatCode(() -> requireEditable(as(user(4L, Role.MODERATOR)))).doesNotThrowAnyException();
    }

    @Test
    void requireEditable_WhoeverMayOnlySeeTheSheet_IsForbidden() {
        inCampaigns(npcCampaign());

        assertThatThrownBy(() -> requireEditable(as(gameMaster)))
                .isInstanceOf(InsufficientPermissionsException.class)
                .hasMessage(FORBIDDEN);
    }

    @Test
    void requireEditable_WhoeverMayNotEvenSeeIt_GetsNotFound() {
        inCampaigns(npcCampaign());

        assertThatThrownBy(() -> requireEditable(as(stranger)))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(NOT_FOUND);
    }

    private void requireEditable(Authentication auth) {
        service.requireEditable(sheet, auth, FORBIDDEN, NOT_FOUND);
    }

    private Campaign npcCampaign() {
        Campaign campaign = Campaign.builder().id(10L).creator(gameMaster).build();
        campaign.getNonPlayerCharacters().add(sheet);
        return campaign;
    }

    private void inCampaigns(Campaign... campaigns) {
        lenient().when(campaignRepository.findByNonPlayerCharacterId(1L)).thenReturn(
                List.of(campaigns).stream().filter(c -> c.getNonPlayerCharacters().contains(sheet)).toList());
        lenient().when(campaignRepository.findActiveByCampaignCharacterSheetId(1L)).thenReturn(List.of(campaigns));
    }

    private void assertVisible(Authentication auth) {
        assertThatCode(() -> service.requireVisible(sheet, auth, NOT_FOUND)).doesNotThrowAnyException();
    }

    private void assertNotFound(Authentication auth) {
        assertThatThrownBy(() -> service.requireVisible(sheet, auth, NOT_FOUND))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(NOT_FOUND);
    }

    private static User user(Long id, Role role) {
        return User.builder().id(id).username("user" + id).role(role).build();
    }

    private static Authentication as(User user) {
        return new UsernamePasswordAuthenticationToken(new CustomUserDetails(user), null);
    }
}
