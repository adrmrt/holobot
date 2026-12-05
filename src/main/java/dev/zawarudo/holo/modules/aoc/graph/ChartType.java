package dev.zawarudo.holo.modules.aoc.graph;

public enum ChartType {
    /**
     * Per day: members with two, one and no stars, side by side.
     */
    BAR_CHART,
    /**
     * Per day: members with two, one and no stars, stacked.
     */
    STACKED_BAR_CHART,
    /**
     * Per day: when members got the first star, relative to the unlock.
     */
    SOLVE_TIMING,
    /**
     * Per day: median minutes between the first and the second star.
     */
    PART2_EFFORT,
    /**
     * Cumulative stars of all members over December up to today, and after December once it is over.
     */
    STARS_OVER_TIME
}
