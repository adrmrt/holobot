package dev.zawarudo.holo.modules.aoc;

import dev.zawarudo.holo.modules.aoc.data.AdventOfCodeClient;
import io.github.cdimascio.dotenv.Dotenv;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventOfCodeIT {

    private static final int LEADERBOARD_ID = 1501119;

    private static String token;

    @BeforeAll
    static void setup() {
        token = Dotenv.configure().ignoreIfMissing().load().get("AOC_TOKEN");
        Assumptions.assumeTrue(token != null && !token.isBlank(), "AOC_TOKEN not set - skipping AoC tests");
    }

    // Also fails when the session token has expired
    @ParameterizedTest
    @CsvSource({"2024, 25", "2025, 12"})
    void getLeaderboard_returnsOneEntryPerPuzzleDay(int year, int expectedDays) throws Exception {
        assertEquals(expectedDays, AdventOfCodeClient.getLeaderboard(year, LEADERBOARD_ID, token).days().size());
    }
}
