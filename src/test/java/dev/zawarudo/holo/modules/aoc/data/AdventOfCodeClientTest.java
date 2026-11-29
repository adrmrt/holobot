package dev.zawarudo.holo.modules.aoc.data;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventOfCodeClientTest {

    @ParameterizedTest
    @CsvSource({
        "2026-11-01T00:00:00-05:00, 0",
        "2026-11-30T23:59:59-05:00, 0",
        "2026-12-01T00:00:00-05:00, 1",
        "2026-12-01T05:59:59+01:00, 0", // Zurich, before unlock
        "2026-12-01T06:00:00+01:00, 1", // Zurich, at unlock
        "2026-12-01T23:59:59-05:00, 1",
        "2026-12-02T00:00:00-05:00, 2",
        "2026-12-12T00:00:00-05:00, 12",
        "2026-12-25T00:00:00-05:00, 12",
        "2027-03-01T00:00:00-05:00, 12",
    })
    void getUnlockedDays(OffsetDateTime now, int expected) {
        assertEquals(expected, AdventOfCodeClient.getUnlockedDays(2026, 12, now.toInstant()));
    }
}
