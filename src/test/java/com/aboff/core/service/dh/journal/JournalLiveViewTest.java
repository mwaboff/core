package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalChangedMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalLineMessage;
import com.aboff.core.model.dto.dh.response.journal.JournalPingMessage;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests what a live connection makes of somebody's journal: when they hear of a change, and which
 * messages they get.
 */
class JournalLiveViewTest {

    private static final JournalLineMessage LINE = new JournalLineMessage("page", "line", "words", true);
    private static final JournalPingMessage PING = new JournalPingMessage("map", 0.25, 0.75, "Maren");

    private final JournalLiveView player = new JournalLiveView(true, "r1", "a1", "line", Set.of("map"));
    private final JournalLiveView gameMaster = new JournalLiveView(false, "r1", "a1", "line", Set.of("map"));

    @Test
    void sendsTheRevisionOfTheStatus() {
        assertThat(player.message()).isEqualTo(new JournalChangedMessage("r1"));
    }

    /** Nobody announces what only the whole revision covers, so it must not count. */
    @Test
    void onlyWhatIsAnnouncedAndTheLiveLineAreNews() {
        assertThat(new JournalLiveView(true, "r2", "a1", "line", Set.of()).known()).isEqualTo(player.known());

        assertThat(new JournalLiveView(true, "r1", "a2", "line", Set.of("map")).known()).isNotEqualTo(player.known());
        assertThat(new JournalLiveView(true, "r1", "a1", "other", Set.of("map")).known()).isNotEqualTo(player.known());
        assertThat(new JournalLiveView(true, "r1", "a1", null, Set.of("map")).known()).isNotEqualTo(player.known());
    }

    @Test
    void onlyPlayersGetTheLineAndOnlyWhileItIsTheLiveOne() {
        assertThat(player.allows(LINE)).isTrue();
        assertThat(gameMaster.allows(LINE)).isFalse();
        assertThat(new JournalLiveView(true, "r1", "a1", "other", Set.of("map")).allows(LINE)).isFalse();
        assertThat(new JournalLiveView(true, "r1", "a1", null, Set.of("map")).allows(LINE)).isFalse();
    }

    @Test
    void whoeverSeesTheMapGetsThePing() {
        assertThat(player.allows(PING)).isTrue();
        assertThat(gameMaster.allows(PING)).isTrue();
        assertThat(new JournalLiveView(true, "r1", "a1", "line", Set.of("other")).allows(PING)).isFalse();
    }

    @Test
    void nobodyGetsAnythingElse() {
        assertThat(gameMaster.allows("words")).isFalse();
    }
}
