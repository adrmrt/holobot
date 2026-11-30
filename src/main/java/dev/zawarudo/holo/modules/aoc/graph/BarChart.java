package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;

import java.awt.*;

public class BarChart extends AdventOfCodeGraph {

    public BarChart(Leaderboard leaderboard) {
        super(leaderboard);
    }

    protected BarChart(Leaderboard leaderboard, int columns, int maxValue) {
        super(leaderboard, columns, maxValue);
    }

    /**
     * Draws the bars for each AdventDay.
     */
    @Override
    protected void drawData(Graphics2D g2d) {
        int thickness = colWidth / 5;
        int x = OFFSET_X1 + thickness + thickness / 4;

        for (AdventDay day : leaderboard.days()) {
            renderStarCountBars(g2d, day, x, thickness);
            x += colWidth;
        }
    }

    /**
     * Draws bars for two stars, one star and no star of the given day side by side, starting at {@code x}.
     */
    protected void renderStarCountBars(Graphics2D g2d, AdventDay day, int x, int thickness) {
        renderBar(g2d, theme.getTwoStarsColor(), day.goldCount(), x, 0, thickness);
        renderBar(g2d, theme.getOneStarColor(), day.silverCount(), x + thickness, 0, thickness);
        renderBar(g2d, theme.getNoStarsColor(), day.grayCount(), x + 2 * thickness, 0, thickness);
    }

    /**
     * Draws a bar for the given count, starting {@code offset} pixels above the x-axis.
     *
     * @return The offset of the bar's top, for stacking the next bar on it.
     */
    protected int renderBar(Graphics2D g2d, Paint color, int count, int x, int offset, int width) {
        g2d.setPaint(color);
        int height = graphHeight * count / maxCount;
        g2d.fillRect(x, OFFSET_Y1 + graphHeight - offset - height, width, height);
        return offset + height;
    }
}
