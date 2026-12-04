package dev.zawarudo.holo.commands.image;

import dev.zawarudo.holo.commands.CapturingReply;
import dev.zawarudo.holo.commands.FakeInvocation;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.modules.aoc.graph.ChartType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AoCStatsCmdTest {

    private static final ZonedDateTime NOVEMBER_2026 = ZonedDateTime.of(2026, 11, 30, 12, 0, 0, 0, ZoneId.of("Europe/Zurich"));
    private static final ZonedDateTime DECEMBER_2026 = ZonedDateTime.of(2026, 12, 1, 0, 0, 0, 0, ZoneId.of("Europe/Zurich"));

    private static String execute(String... args) {
        CapturingReply reply = new CapturingReply();
        CommandContext ctx = new CommandContext(
            "aoc", "aoc", List.of(args),
            new FakeInvocation(), reply,
            false, false, "!", null
        );
        new AoCStatsCmd().execute(ctx);
        return reply.lastError;
    }

    @ParameterizedTest
    @ValueSource(strings = {"2014", "2999"})
    void invalidYear_showsError(String arg) {
        String error = execute(arg);

        assertNotNull(error);
        assertTrue(error.startsWith("Please provide a year between 2015 and "));
    }

    // The chart is a lasting result that replies to the invoking message, so the command keeps it, also on an error
    @Test
    void keepsInvokingMessage() {
        FakeInvocation invocation = new FakeInvocation();
        CommandContext ctx = new CommandContext(
            "aoc", "aoc", List.of("abc"),
            invocation, new CapturingReply(),
            false, false, "!", null
        );
        new AoCStatsCmd().execute(ctx);

        assertFalse(invocation.invokeDeleted());
    }

    @Test
    void unknownChart_showsError() {
        assertEquals("Unknown chart `abc`. Use `stars`, `bars`, `effort`, `pace` or `timeline`.", execute("abc"));
    }

    @Test
    void twoYears_showsError() {
        assertEquals("Please provide only one year.", execute("2023", "2024"));
    }

    // Also when both keywords mean the same chart
    @ParameterizedTest
    @CsvSource({"effort, pace", "p2, effort"})
    void twoCharts_showsError(String first, String second) {
        assertEquals("Please provide only one chart type.", execute(first, second));
    }

    @Test
    void noArgs_showsLatestEventAsStackedChart() {
        assertEquals(new AoCStatsCmd.Request(2025, ChartType.STACKED_BAR_CHART), AoCStatsCmd.parse(List.of(), NOVEMBER_2026));
        assertEquals(new AoCStatsCmd.Request(2026, ChartType.STACKED_BAR_CHART), AoCStatsCmd.parse(List.of(), DECEMBER_2026));
    }

    @ParameterizedTest
    @CsvSource({
        "stars, STACKED_BAR_CHART", "stacked, STACKED_BAR_CHART",
        "bars, BAR_CHART", "grouped, BAR_CHART",
        "effort, PART2_EFFORT", "part2, PART2_EFFORT", "P2, PART2_EFFORT",
        "pace, SOLVE_TIMING", "when, SOLVE_TIMING", "timing, SOLVE_TIMING",
        "timeline, STARS_OVER_TIME", "history, STARS_OVER_TIME"
    })
    void chartKeyword_selectsChart(String keyword, ChartType chart) {
        assertEquals(new AoCStatsCmd.Request(2025, chart), AoCStatsCmd.parse(List.of(keyword), NOVEMBER_2026));
    }

    @Test
    void yearAndChart_workInEitherOrder() {
        AoCStatsCmd.Request expected = new AoCStatsCmd.Request(2024, ChartType.PART2_EFFORT);

        assertEquals(expected, AoCStatsCmd.parse(List.of("effort", "2024"), NOVEMBER_2026));
        assertEquals(expected, AoCStatsCmd.parse(List.of("2024", "effort"), NOVEMBER_2026));
    }
}
