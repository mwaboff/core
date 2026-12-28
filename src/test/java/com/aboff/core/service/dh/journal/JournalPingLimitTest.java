package com.aboff.core.service.dh.journal;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class JournalPingLimitTest {

    private final JournalPingLimit limit = new JournalPingLimit();

    @Test
    void fourPingsInASecondGoOut() {
        assertThat(LongStream.of(0, 100, 200, 300, 400, 999).filter(time -> allows(7, time)))
                .containsExactly(0L, 100L, 200L, 300L);
    }

    @Test
    void aSecondLaterThereIsRoomAgain() {
        LongStream.of(0, 100, 200, 300).forEach(time -> allows(7, time));

        assertThat(allows(7, 1_000)).isTrue();
        assertThat(allows(7, 1_050)).isFalse();
        assertThat(allows(7, 1_100)).isTrue();
    }

    @Test
    void nobodyIsHeldUpByTheOthers() {
        LongStream.range(0, 50).forEach(time -> allows(7, time));

        assertThat(allows(8, 50)).isTrue();
    }

    private boolean allows(long userId, long millis) {
        return limit.allows(userId, Duration.ofMillis(millis).toNanos());
    }
}
