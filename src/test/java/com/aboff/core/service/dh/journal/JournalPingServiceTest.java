package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.request.journal.JournalPingRequest;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import com.aboff.core.model.entity.User;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.dh.CampaignService;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.OwnerRow;
import com.aboff.core.service.live.LiveConnections;
import com.aboff.core.service.live.LiveMessage;
import com.aboff.core.service.live.LiveTopic;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class JournalPingServiceTest {

    private static final Long CAMPAIGN = 1L;
    private static final Long SAM = 7L;
    private static final JournalPingRequest SPOT = new JournalPingRequest(0.25, 0.75);

    @Mock
    private JournalAccess journalAccess;

    @Mock
    private JournalVisibility journalVisibility;

    @Mock
    private JournalPingLimit pingLimit;

    @Mock
    private LiveConnections liveConnections;

    @Mock
    private JournalCharacterRepository characterRepository;

    @Mock
    private CampaignRepository campaignRepository;

    @Mock
    private CampaignService campaignService;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private JournalPingService pingService;

    @BeforeEach
    void setUp() {
        comesFrom(new JournalViewer(CAMPAIGN, SAM, false));
        when(journalVisibility.isMapVisible(any(), eq("map"))).thenReturn(true);
        when(pingLimit.allows(anyLong(), anyLong())).thenReturn(true);
        when(userRepository.getReferenceById(SAM)).thenReturn(User.builder().id(SAM).username("sam").build());
    }

    @Test
    void aPlayerPingsAsTheirCharacter() {
        plays(new OwnerRow(8L, "Pell"), new OwnerRow(SAM, "Maren"));

        assertPingedAs("Maren");
    }

    @Test
    void aPlayerWithoutOneCharacterPingsUnderTheirOwnName() {
        plays(new OwnerRow(8L, "Pell"));
        assertPingedAs("sam");
    }

    @Test
    void aPlayerWithSeveralCharactersPingsUnderTheirOwnName() {
        plays(new OwnerRow(SAM, "Maren"), new OwnerRow(SAM, "Tomas"));
        assertPingedAs("sam");
    }

    @Test
    void aGameMasterIsNotNamed() {
        comesFrom(new JournalViewer(CAMPAIGN, SAM, true));
        plays(new OwnerRow(SAM, "Maren"));

        assertPingedAs("GM");
    }

    @Test
    void onePingTooManyIsDropped() {
        when(pingLimit.allows(eq(SAM), anyLong())).thenReturn(false);

        pingService.ping(CAMPAIGN, "map", SPOT, null);

        verifyNoInteractions(liveConnections);
    }

    @Test
    void aMapThatIsNotVisibleIsNotFound() {
        assertThatThrownBy(() -> pingService.ping(CAMPAIGN, "hidden", SPOT, null))
                .isInstanceOf(EntityNotFoundException.class).hasMessage("Not found");
        verifyNoInteractions(liveConnections, pingLimit);
    }

    private void comesFrom(JournalViewer viewer) {
        when(journalAccess.member(eq(CAMPAIGN), any())).thenReturn(viewer);
    }

    private void plays(OwnerRow... characters) {
        when(characterRepository.findOwners(CAMPAIGN)).thenReturn(List.of(characters));
    }

    private void assertPingedAs(String name) {
        pingService.ping(CAMPAIGN, "map", SPOT, null);

        verify(liveConnections).pass(new LiveTopic("journal", CAMPAIGN), LiveMessage.moment(
                "ping", new JournalPingMessage("map", 0.25, 0.75, name), Duration.ofSeconds(3)));
    }
}
