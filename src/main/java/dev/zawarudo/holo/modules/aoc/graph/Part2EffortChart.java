package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.data.Member;

import java.awt.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Per day: the median minutes between the first and the second star. Independent of when members solve.
 * The last day has no bar: its second star is free once all others are collected.
 */
public class Part2EffortChart extends BarChart {

    /**
     * Median minutes per day (index day - 1), or -1 without data.
     */
    private final long[] medians;

    public Part2EffortChart(Leaderboard leaderboard) {
        long[] medians = medianMinutes(leaderboard);
        super(leaderboard, medians.length, (int) Arrays.stream(medians, 0, medians.length - 1).max().orElse(0));
        this.medians = medians;
    }

    private static long[] medianMinutes(Leaderboard leaderboard) {
        long[] medians = new long[leaderboard.days().size()];
        for (int day = 1; day <= medians.length; day++) {
            List<Long> minutes = new ArrayList<>();
            for (Member member : leaderboard.members()) {
                if (member.part1().containsKey(day) && member.part2().containsKey(day)) {
                    minutes.add(Duration.between(member.part1().get(day), member.part2().get(day)).toMinutes());
                }
            }
            minutes.sort(null);
            medians[day - 1] = minutes.isEmpty() ? -1 : minutes.get(minutes.size() / 2);
        }
        return medians;
    }

    @Override
    protected String chartName() {
        return "Part 2 effort";
    }

    @Override
    protected String yAxisLabel() {
        return "Minutes";
    }

    @Override
    protected List<LegendEntry> legendEntries() {
        return List.of(new LegendEntry("Median minutes from part 1 to part 2", theme.getSeriesColor(0)));
    }

    @Override
    protected void renderStarCountBars(Graphics2D g2d, AdventDay day, int x, int thickness) {
        int width = thickness * 3;
        String label;
        int labelBottom;

        if (day.day() == columns) {
            label = "free";
            labelBottom = OFFSET_Y1 + graphHeight - 8;
        } else if (medians[day.day() - 1] >= 0) {
            int minutes = (int) medians[day.day() - 1];
            labelBottom = OFFSET_Y1 + graphHeight - renderBar(g2d, theme.getSeriesColor(0), minutes, x, 0, width) - 6;
            label = String.valueOf(minutes);
        } else {
            return;
        }

        g2d.setFont(font.deriveFont(FONT_SIZE * 0.8f));
        g2d.setPaint(theme.getTextColor());
        FontMetrics metrics = g2d.getFontMetrics();
        g2d.drawString(label, x + width / 2 - metrics.stringWidth(label) / 2, labelBottom);
    }
}
