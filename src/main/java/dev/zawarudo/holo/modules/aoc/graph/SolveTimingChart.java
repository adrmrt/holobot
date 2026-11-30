package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.data.Member;

import java.awt.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * Per day: how long after the unlock members got the first star. Shows late solvers as their own segment.
 */
public class SolveTimingChart extends BarChart {

    private static final String[] BUCKETS = {"Unlock day", "Within a week", "Later in December", "After December"};

    /**
     * Number of members per day (index day - 1) and bucket.
     */
    private final int[][] counts;

    /**
     * Scaled to the busiest day, since members without a first star don't appear.
     */
    public SolveTimingChart(Leaderboard leaderboard) {
        int[][] counts = new int[leaderboard.days().size()][BUCKETS.length];
        Instant yearEnd = Leaderboard.unlockTime(leaderboard.year(), 31).plus(Duration.ofDays(1));
        for (Member member : leaderboard.members()) {
            member.part1().forEach((day, time) -> {
                Duration sinceUnlock = Duration.between(Leaderboard.unlockTime(leaderboard.year(), day), time);
                int bucket;
                if (sinceUnlock.toHours() < 24) {
                    bucket = 0;
                } else if (sinceUnlock.toDays() < 7) {
                    bucket = 1;
                } else if (time.isBefore(yearEnd)) {
                    bucket = 2;
                } else {
                    bucket = 3;
                }
                counts[day - 1][bucket]++;
            });
        }
        int busiestDay = Arrays.stream(counts).mapToInt(day -> Arrays.stream(day).sum()).max().orElse(0);

        super(leaderboard, counts.length, busiestDay);
        this.counts = counts;
    }

    @Override
    protected String chartName() {
        return "When people solved";
    }

    @Override
    protected List<LegendEntry> legendEntries() {
        List<Color> colors = colors();
        return List.of(
            new LegendEntry(BUCKETS[0], colors.get(0)),
            new LegendEntry(BUCKETS[1], colors.get(1)),
            new LegendEntry(BUCKETS[2], colors.get(2)),
            new LegendEntry(BUCKETS[3], colors.get(3))
        );
    }

    @Override
    protected void renderStarCountBars(Graphics2D g2d, AdventDay day, int x, int thickness) {
        List<Color> colors = colors();
        int offset = 0;
        for (int bucket = 0; bucket < BUCKETS.length; bucket++) {
            offset = renderBar(g2d, colors.get(bucket), counts[day.day() - 1][bucket], x, offset, thickness * 3);
        }
    }

    private List<Color> colors() {
        return List.of(theme.getSeriesColor(0), theme.getSeriesColor(1), theme.getSeriesColor(2), theme.getSeriesColor(3));
    }
}
