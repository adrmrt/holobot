package dev.zawarudo.holo.modules.minecraft;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RconEndpointTest {

    @Test
    void parse_validValue_normalizesTheAddressAndKeepsThePassword() {
        assertEquals(Optional.of(new RconEndpoint("play.example.com", 25575, "pass word #1")),
            RconEndpoint.parse("  Play.Example.com:25565   25575 pass word #1 "));
    }

    @Test
    void parse_customPort_staysInTheAddressButNotInTheHost() {
        RconEndpoint endpoint = RconEndpoint.parse("play.example.com:25566 25575 pw").orElseThrow();
        assertEquals("play.example.com:25566", endpoint.address());
        assertEquals("play.example.com", endpoint.host());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "play.example.com", "play.example.com 25575", "play.example.com pw 25575",
        "play.example.com 0 pw", "play.example.com 65536 pw"})
    void parse_malformedValue_isEmpty(String value) {
        assertTrue(RconEndpoint.parse(value).isEmpty());
    }

    @Test
    void toString_leavesThePasswordOut() {
        assertFalse(new RconEndpoint("play.example.com", 25575, "secret").toString().contains("secret"));
    }
}
