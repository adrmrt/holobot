package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.data.Member;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventOfCodeGraphTest {

    private static final Instant DAY1 = Leaderboard.unlockTime(2025, 1);

    private static final Leaderboard LEADERBOARD = new Leaderboard(2025, 1,
        List.of(
            new AdventDay(1, 1, 1, 1),
            new AdventDay(2, 1, 0, 2),
            new AdventDay(3, 0, 0, 0) // not unlocked yet
        ),
        List.of(
            new Member(
                Map.of(1, DAY1.plus(Duration.ofMinutes(10)), 2, DAY1.plus(Duration.ofDays(1).plusMinutes(5))),
                Map.of(1, DAY1.plus(Duration.ofMinutes(30)), 2, DAY1.plus(Duration.ofDays(1).plusMinutes(50)))),
            new Member(Map.of(1, DAY1.plus(Duration.ofDays(40))), Map.of()), // solved after December
            new Member(Map.of(), Map.of())
        ));

    // Catches missing theme/font resources and layout errors, which only fail at runtime
    @ParameterizedTest
    @EnumSource(ChartType.class)
    void generateImage_rendersFullImage(ChartType type) {
        BufferedImage image = AdventOfCodeGraph.createGraph(type, LEADERBOARD).generateImage();

        assertEquals(1500, image.getWidth());
        assertEquals(1200, image.getHeight());
    }

    // One column per December day up to today, plus "Later" once December is over
    @ParameterizedTest
    @CsvSource({"-1, 1", "0, 1", "4, 5", "30, 31", "31, 32", "400, 32"})
    void starsOverTime_showsDaysUpToToday(int daysAfterUnlock, int columns) {
        StarsOverTimeChart chart = new StarsOverTimeChart(LEADERBOARD, DAY1.plus(Duration.ofDays(daysAfterUnlock).plusHours(12)));

        assertEquals(columns, chart.columns);
        assertEquals(1500, chart.generateImage().getWidth());
    }

    // SOLVE_TIMING uses all four series colors, so a theme with fewer fails here
    @ParameterizedTest
    @EnumSource(GraphTheme.class)
    void generateImage_rendersEveryTheme(GraphTheme theme) {
        AdventOfCodeGraph graph = AdventOfCodeGraph.createGraph(ChartType.SOLVE_TIMING, LEADERBOARD);
        graph.setTheme(theme);

        assertEquals(1500, graph.generateImage().getWidth());
    }
}
