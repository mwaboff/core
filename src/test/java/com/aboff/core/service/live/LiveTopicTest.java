package com.aboff.core.service.live;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LiveTopicTest {

    @Test
    void isReadAsItIsWritten() {
        LiveTopic topic = LiveTopic.parse("weather:12");

        assertThat(topic).isEqualTo(new LiveTopic("weather", 12L)).hasToString("weather:12");
    }

    /** Only one way to write each topic, so that the browser finds its own again in the messages. */
    @ParameterizedTest
    @ValueSource(strings = {"", "weather", "weather:", ":12", "weather:x", "weather:012", "weather:-1", "weather:0",
            "weather:1:2", " weather:1", "weather:1234567890123456789", "wea\nther:1"})
    void nothingElseIsATopic(String text) {
        assertThatThrownBy(() -> LiveTopic.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }
}
