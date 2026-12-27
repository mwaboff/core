package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalChanged;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.enums.Role;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.CampaignService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JournalAccessTest {

    private static final Long CAMPAIGN = 1L;

    private final User creator = person(1L, Role.USER);
    private final User gameMaster = person(2L, Role.USER);
    private final User gameMasterWhoPlays = person(3L, Role.USER);
    private final User sam = person(4L, Role.USER);
    private final User adminWhoPlays = person(5L, Role.ADMIN);
    private final User owner = person(6L, Role.OWNER);

    @Mock
    private CampaignRepository campaignRepository;

    @Mock
    private CampaignService campaignService;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private JournalAccess access;

    private Campaign campaign;

    @BeforeEach
    void setUp() {
        campaign = Campaign.builder()
                .id(CAMPAIGN)
                .creator(creator)
                .gameMasters(new HashSet<>(Set.of(gameMaster, gameMasterWhoPlays)))
                .players(new HashSet<>(Set.of(sam, adminWhoPlays, gameMasterWhoPlays)))
                .build();
        when(campaignRepository.findActiveById(CAMPAIGN)).thenReturn(Optional.of(campaign));
        when(campaignRepository.findActiveByIdForUpdate(CAMPAIGN)).thenReturn(Optional.of(campaign));
    }

    // ==================== member ====================

    @Test
    void aMemberIsAGameMasterOrAPlayer() {
        for (User person : List.of(creator, gameMaster, gameMasterWhoPlays)) {
            assertThat(access.member(CAMPAIGN, auth(person)))
                    .isEqualTo(new JournalViewer(CAMPAIGN, person.getId(), true));
        }
        for (User person : List.of(sam, adminWhoPlays)) {
            assertThat(access.member(CAMPAIGN, auth(person)))
                    .isEqualTo(new JournalViewer(CAMPAIGN, person.getId(), false));
        }
    }

    @Test
    void whoIsNotInTheCampaignIsNoMember() {
        assertThatThrownBy(() -> access.member(CAMPAIGN, auth(owner)))
                .isInstanceOf(EntityNotFoundException.class).hasMessage("Not found");
        assertThatThrownBy(() -> access.memberWithLock(CAMPAIGN, auth(owner)))
                .isInstanceOf(EntityNotFoundException.class).hasMessage("Not found");
        assertThatThrownBy(() -> access.member(2L, auth(sam))).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> access.memberWithLock(2L, auth(sam))).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void aMemberCanLockTheCampaignWithoutChangingTheJournal() {
        assertThat(access.memberWithLock(CAMPAIGN, auth(sam)))
                .isEqualTo(new JournalViewer(CAMPAIGN, sam.getId(), false));

        verify(campaignRepository).findActiveByIdForUpdate(CAMPAIGN);
        verify(campaignRepository, never()).findActiveById(CAMPAIGN);
        verifyNoInteractions(eventPublisher);
    }

    // ==================== reader ====================

    @Test
    void aPlayerReadsForThemselves() {
        assertThat(access.reader(CAMPAIGN, null, auth(sam))).isEqualTo(new JournalViewer(CAMPAIGN, sam.getId(), false));
    }

    @Test
    void anAdminWhoPlaysIsAPlayer() {
        assertThat(access.reader(CAMPAIGN, null, auth(adminWhoPlays)).isGameMaster()).isFalse();
    }

    @Test
    void whoRunsTheCampaignReadsAsOneOfThePlayers() {
        for (User person : List.of(creator, gameMaster, gameMasterWhoPlays)) {
            assertThat(access.reader(CAMPAIGN, sam.getId(), auth(person)))
                    .isEqualTo(new JournalViewer(CAMPAIGN, sam.getId(), false));
        }
    }

    @Test
    void aGameMasterHasToNameAPlayer() {
        for (Long userId : new Long[] {null, owner.getId(), gameMaster.getId(), gameMasterWhoPlays.getId()}) {
            assertThatThrownBy(() -> access.reader(CAMPAIGN, userId, auth(gameMaster)))
                    .isInstanceOfSatisfying(InvalidFieldException.class,
                            exception -> assertThat(exception.getField()).isEqualTo("as"));
        }
    }

    @Test
    void aPlayerCannotNameAnybody() {
        assertNotFound(() -> access.reader(CAMPAIGN, adminWhoPlays.getId(), auth(sam)));
        assertNotFound(() -> access.reader(CAMPAIGN, sam.getId(), auth(sam)));
    }

    @Test
    void nobodyElseReadsAnything() {
        assertNotFound(() -> access.reader(CAMPAIGN, null, auth(owner)));
        assertNotFound(() -> access.reader(CAMPAIGN, sam.getId(), auth(owner)));
        assertNotFound(() -> access.reader(99L, null, auth(sam)));
    }

    // ==================== gameMaster ====================

    @Test
    void whoRunsTheCampaignIsAGameMaster() {
        for (User person : List.of(creator, gameMaster, gameMasterWhoPlays)) {
            assertThat(access.gameMaster(CAMPAIGN, auth(person)))
                    .isEqualTo(new JournalViewer(CAMPAIGN, person.getId(), true));
        }
    }

    @Test
    void nobodyElseIsAGameMaster() {
        for (User person : List.of(sam, adminWhoPlays, owner)) {
            assertNotFound(() -> access.gameMaster(CAMPAIGN, auth(person)));
        }
        assertNotFound(() -> access.gameMaster(99L, auth(creator)));
    }

    // ==================== gameMasterForChange ====================

    @Test
    void aChangeLocksTheCampaignAndIsAnnounced() {
        assertThat(access.gameMasterForChange(CAMPAIGN, auth(gameMaster)))
                .isEqualTo(new JournalViewer(CAMPAIGN, gameMaster.getId(), true));

        verify(campaignRepository, never()).findActiveById(CAMPAIGN);
        verify(eventPublisher).publishEvent(new JournalChanged(CAMPAIGN));
    }

    @Test
    void nobodyElseChangesAnything() {
        assertNotFound(() -> access.gameMasterForChange(CAMPAIGN, auth(sam)));
        assertNotFound(() -> access.gameMasterForChange(CAMPAIGN, auth(owner)));
        assertNotFound(() -> access.gameMasterForChange(99L, auth(creator)));
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void anEndedCampaignIsNotChanged() {
        doThrow(new IllegalStateException("ended"))
                .when(campaignService).validateNotEnded(campaign, "change the journal of");

        assertThatThrownBy(() -> access.gameMasterForChange(CAMPAIGN, auth(gameMaster)))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(eventPublisher);
    }

    // ==================== helpers ====================

    private static void assertNotFound(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOf(EntityNotFoundException.class).hasMessage("Not found");
    }

    private static User person(Long id, Role role) {
        return User.builder().id(id).username("person-" + id).role(role).build();
    }

    private static Authentication auth(User person) {
        return new TestingAuthenticationToken(new CustomUserDetails(person), null);
    }
}
