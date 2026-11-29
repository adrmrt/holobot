package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.AdventDay;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;

import java.awt.*;

public class StackedBarChart extends BarChart {

    public StackedBarChart(Leaderboard leaderboard) {
        super(leaderboard);
    }

    /**
     * Draws one bar of triple width with two stars, one star and no star stacked on top of each other.
     */
    @Override
    protected void renderStarCountBars(Graphics2D g2d, AdventDay day, int x, int thickness) {
        int width = thickness * 3;
        int offset = renderBar(g2d, theme.getTwoStarsColor(), day.goldCount(), x, 0, width);
        offset = renderBar(g2d, theme.getOneStarColor(), day.silverCount(), x, offset, width);
        renderBar(g2d, theme.getNoStarsColor(), day.grayCount(), x, offset, width);
    }
}
