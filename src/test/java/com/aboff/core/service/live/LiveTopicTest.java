package com.aboff.core.service.live;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LiveTopicTest {

    @ParameterizedTest
    @ValueSource(strings = {"weather", "dice-rolls", "rolls2", "x"})
    void isReadAsItIsWritten(String feature) {
        LiveTopic topic = LiveTopic.parse(feature + ":12");

        assertThat(topic).isEqualTo(new LiveTopic(feature, 12L)).hasToString(feature + ":12");
    }

    /** Only one way to write each topic, so that the browser finds its own again in the messages. */
    @ParameterizedTest
    @ValueSource(strings = {"", "weather", "weather:", ":12", "weather:x", "weather:012", "weather:-1", "weather:0",
            "weather:1:2", " weather:1", "weather:1234567890123456789", "wea\nther:1", "-weather:1", "2weather:1",
            "wea_ther:1"})
    void nothingElseIsATopic(String text) {
        assertThatThrownBy(() -> LiveTopic.parse(text)).isInstanceOf(IllegalArgumentException.class);
    }
}
