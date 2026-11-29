package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.Leaderboard;

import java.awt.*;

public class AreaChart extends AdventOfCodeGraph {

    public AreaChart(Leaderboard leaderboard) {
        super(leaderboard);
    }

    @Override
    protected void drawData(Graphics2D g2d) {
        throw new UnsupportedOperationException("This chart is not implemented yet!");
    }
}
