package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.data.Member;

import java.awt.*;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Cumulative first and second stars of all members, as areas over time: one column per day of December
 * (AoC time) up to today, plus a last column for everything after December once December is over.
 */
public class StarsOverTimeChart extends AdventOfCodeGraph {

    /**
     * The column after December 31.
     */
    private static final int LATER = 31;

    private final long[] part1Totals;
    private final long[] part2Totals;

    public StarsOverTimeChart(Leaderboard leaderboard) {
        this(leaderboard, Instant.now());
    }

    StarsOverTimeChart(Leaderboard leaderboard, Instant now) {
        super(leaderboard, (int) Math.clamp(daysSinceUnlock(leaderboard.year(), now) + 1, 1, LATER + 1),
            leaderboard.members().stream().mapToInt(member -> member.part1().size()).sum());

        long[] part1 = new long[columns];
        long[] part2 = new long[columns];
        for (Member member : leaderboard.members()) {
            member.part1().values().forEach(time -> part1[columnOf(time)]++);
            member.part2().values().forEach(time -> part2[columnOf(time)]++);
        }
        part1Totals = runningTotal(part1);
        part2Totals = runningTotal(part2);
    }

    /**
     * Full days from the first unlock of the given year to the given time, negative before it.
     */
    private static long daysSinceUnlock(int year, Instant time) {
        return Math.floorDiv(Duration.between(Leaderboard.unlockTime(year, 1), time).toSeconds(), 86400);
    }

    /**
     * The column of the given time: its December day, or the last column for any later time.
     */
    private int columnOf(Instant time) {
        return (int) Math.clamp(daysSinceUnlock(leaderboard.year(), time), 0, columns - 1);
    }

    private static long[] runningTotal(long[] perColumn) {
        long[] totals = perColumn.clone();
        for (int i = 1; i < totals.length; i++) {
            totals[i] += totals[i - 1];
        }
        return totals;
    }

    @Override
    protected String chartName() {
        return "Stars over time";
    }

    @Override
    protected String columnLabel(int column) {
        if (column == LATER) {
            return "Later";
        }
        // 25 labels fit, as in the charts of the 25-day events
        int day = column + 1;
        return columns <= 25 || day == 1 || day % 5 == 0 ? String.valueOf(day) : null;
    }

    @Override
    protected String xAxisLabel() {
        return "December";
    }

    @Override
    protected String yAxisLabel() {
        return "Stars";
    }

    @Override
    protected List<LegendEntry> legendEntries() {
        return List.of(
            new LegendEntry("First stars", theme.getOneStarColor()),
            new LegendEntry("Second stars", theme.getTwoStarsColor())
        );
    }

    @Override
    protected void drawData(Graphics2D g2d) {
        fillArea(g2d, part1Totals, theme.getOneStarColor());
        fillArea(g2d, part2Totals, theme.getTwoStarsColor());
    }

    /**
     * Fills the area below the line from 0 at the left edge to each column's total at the column's right edge.
     */
    private void fillArea(Graphics2D g2d, long[] totals, Color color) {
        int bottom = OFFSET_Y1 + graphHeight;
        Polygon area = new Polygon();
        area.addPoint(OFFSET_X1, bottom);
        for (int column = 0; column < columns; column++) {
            area.addPoint(OFFSET_X1 + (column + 1) * colWidth, bottom - (int) (graphHeight * totals[column] / maxCount));
        }
        area.addPoint(OFFSET_X1 + graphWidth, bottom);

        g2d.setPaint(color);
        g2d.fillPolygon(area);
    }
}
