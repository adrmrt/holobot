package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AdventOfCodeGraphTest {

    private static final Leaderboard LEADERBOARD = new Leaderboard(2026, 1, 5, List.of(
        new AdventDay(1, 3, 1, 1),
        new AdventDay(2, 1, 2, 2),
        new AdventDay(3, 0, 0, 0) // not unlocked yet
    ));

    // Catches missing theme/font resources, which only fail at runtime
    @ParameterizedTest
    @EnumSource(value = ChartType.class, names = {"BAR_CHART", "STACKED_BAR_CHART"})
    void generateImage_rendersFullImage(ChartType type) {
        BufferedImage image = AdventOfCodeGraph.createGraph(type, LEADERBOARD).generateImage();

        assertEquals(1500, image.getWidth());
        assertEquals(1200, image.getHeight());
    }
}
