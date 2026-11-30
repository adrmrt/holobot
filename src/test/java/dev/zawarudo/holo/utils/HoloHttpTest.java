package dev.zawarudo.holo.utils;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HoloHttpTest {

    @Test
    void parseRetryAfter_readsSeconds() {
        assertEquals(Duration.ofSeconds(120), HoloHttp.parseRetryAfter("120"));
        assertEquals(Duration.ofSeconds(5), HoloHttp.parseRetryAfter(" 5 "));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "-1", "Wed, 21 Oct 2015 07:28:00 GMT"})
    void parseRetryAfter_withoutSeconds_isNull(String value) {
        assertNull(HoloHttp.parseRetryAfter(value));
    }
}
