package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.data.Member;
import dev.zawarudo.holo.utils.FontUtils;

import java.awt.*;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Per day: the median minutes between the first and the second star as a bar, and next to it a box from the first
 * to the third quartile, with the average and one standard deviation around it. Independent of when members solve.
 * Gaps over 24 hours count as 24 hours: those members still count as slow, but one who came back months later
 * can't dominate the average.
 * The last day has no bars: its second star is free once all others are collected.
 */
public class Part2EffortChart extends BarChart {

    private static final long MAX_MINUTES = Duration.ofHours(24).toMinutes();

    /**
     * Sorted minutes per day (index day - 1), one entry per member with both stars, at most {@link #MAX_MINUTES}.
     */
    private final List<List<Long>> minutes;

    public Part2EffortChart(Leaderboard leaderboard) {
        List<List<Long>> minutes = minutesPerDay(leaderboard);
        List<List<Long>> days = minutes.subList(0, minutes.size() - 1).stream().filter(day -> !day.isEmpty()).toList();
        long medians = days.stream().mapToLong(day -> quartile(day, 2)).max().orElse(0);
        long tops = days.stream()
            .mapToLong(day -> Math.max(quartile(day, 3), Math.round(average(day) + standardDeviation(day))))
            .max().orElse(0);
        // Headroom above the tallest median keeps its label below the header; the box has no label
        super(leaderboard, minutes.size(), (int) Math.max(medians + medians / 8, tops));
        this.minutes = minutes;
    }

    private static List<List<Long>> minutesPerDay(Leaderboard leaderboard) {
        List<List<Long>> days = new ArrayList<>();
        for (int day = 1; day <= leaderboard.days().size(); day++) {
            List<Long> minutes = new ArrayList<>();
            for (Member member : leaderboard.members()) {
                if (member.part1().containsKey(day) && member.part2().containsKey(day)) {
                    long effort = Duration.between(member.part1().get(day), member.part2().get(day)).toMinutes();
                    minutes.add(Math.min(effort, MAX_MINUTES));
                }
            }
            minutes.sort(null);
            days.add(minutes);
        }
        return days;
    }

    /**
     * The given quartile of the sorted, non-empty minutes: 1 for the first, 2 for the median, 3 for the third.
     */
    private static long quartile(List<Long> sorted, int quartile) {
        return sorted.get(sorted.size() * quartile / 4);
    }

    private static double average(List<Long> minutes) {
        return minutes.stream().mapToLong(Long::longValue).average().orElse(0);
    }

    /**
     * The population standard deviation of the minutes.
     */
    private static double standardDeviation(List<Long> minutes) {
        double average = average(minutes);
        return Math.sqrt(minutes.stream().mapToDouble(m -> (m - average) * (m - average)).average().orElse(0));
    }

    @Override
    protected String chartName() {
        return "Part 2 effort";
    }

    @Override
    protected String yAxisLabel() {
        return "Minutes from part 1 to part 2 (capped at 24 hours)";
    }

    @Override
    protected List<LegendEntry> legendEntries() {
        return List.of(
            new LegendEntry("Median", theme.getSeriesColor(0)),
            new LegendEntry("Q1 to Q3", theme.getTextColor(), Marker.BOX),
            new LegendEntry("Average \u00B1 std", theme.getTextColor(), Marker.WHISKER)
        );
    }

    /**
     * Draws the median bar with its value, and next to it the quartile box with the average line and its whisker.
     */
    @Override
    protected void renderStarCountBars(Graphics2D g2d, AdventDay day, int x, int thickness) {
        int left = OFFSET_X1 + (day.day() - 1) * colWidth;
        g2d.setFont(font.deriveFont(FONT_SIZE * 0.8f));

        if (day.day() == columns) {
            FontMetrics metrics = g2d.getFontMetrics();
            g2d.setPaint(theme.getTextColor());
            g2d.drawString("free", left + colWidth / 2 - metrics.stringWidth("free") / 2, OFFSET_Y1 + graphHeight - 8);
            return;
        }

        List<Long> dayMinutes = minutes.get(day.day() - 1);
        if (dayMinutes.isEmpty()) {
            return;
        }
        int width = colWidth * 2 / 5;
        int medianX = left + colWidth / 10;
        int boxX = left + colWidth / 2;
        long median = quartile(dayMinutes, 2);

        int medianTop = renderBar(g2d, theme.getSeriesColor(0), (int) median, medianX, 0, width);
        renderLabel(g2d, String.valueOf(median), medianX, width, medianTop);

        renderBox(g2d, boxX, width, quartile(dayMinutes, 1), quartile(dayMinutes, 3), average(dayMinutes), standardDeviation(dayMinutes));
    }

    /**
     * Pixels from the x-axis to the given value.
     */
    private int height(double value) {
        return (int) (graphHeight * value / maxCount);
    }

    /**
     * Draws a hollow box from the first to the third quartile, a line across it at the average, and a whisker from
     * one standard deviation below the average (at least 0) to one above.
     */
    private void renderBox(Graphics2D g2d, int x, int width, long q1, long q3, double average, double deviation) {
        int axisY = OFFSET_Y1 + graphHeight;
        int averageY = axisY - height(average);

        Stroke stroke = g2d.getStroke();
        g2d.setStroke(new BasicStroke(3));
        g2d.setPaint(theme.getTextColor());
        g2d.drawRect(x, axisY - height(q3), width, height(q3) - height(q1));
        g2d.drawLine(x, averageY, x + width, averageY);
        drawWhisker(g2d, x + width / 2, axisY - height(average + deviation), axisY - height(Math.max(0, average - deviation)), width / 2);
        g2d.setStroke(stroke);
    }

    /**
     * Draws a value centered above a bar {@code height} pixels tall. The value reads upwards when the y-axis maximum
     * is wider than a bar, so all labels in a chart share one direction.
     */
    private void renderLabel(Graphics2D g2d, String label, int x, int width, int height) {
        int labelBottom = OFFSET_Y1 + graphHeight - height - 6;
        Font labelFont = g2d.getFont();
        FontMetrics metrics = g2d.getFontMetrics();

        g2d.setPaint(theme.getTextColor());
        if (metrics.stringWidth(String.valueOf(maxCount)) <= width) {
            g2d.drawString(label, x + width / 2 - metrics.stringWidth(label) / 2, labelBottom);
        } else {
            g2d.setFont(FontUtils.rotate(labelFont, -90));
            g2d.drawString(label, x + width / 2 - metrics.getHeight() / 2 + metrics.getAscent(), labelBottom);
            g2d.setFont(labelFont);
        }
    }
}
