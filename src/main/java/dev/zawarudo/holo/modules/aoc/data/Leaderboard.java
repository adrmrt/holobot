package dev.zawarudo.holo.modules.aoc.data;

import java.util.List;

/**
 * A private leaderboard of one Advent of Code event.
 *
 * @param year         The year of the event.
 * @param id           The ID of the leaderboard.
 * @param participants The number of leaderboard members.
 * @param days         One entry per puzzle day of the event (25 until 2024, 12 since 2025).
 *                     Days that are not unlocked yet have all counts set to 0.
 */
public record Leaderboard(int year, int id, int participants, List<AdventDay> days) {
}
