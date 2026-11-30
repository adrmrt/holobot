package dev.zawarudo.holo.modules.aoc.data;

import java.time.Instant;
import java.util.Map;

/**
 * The times a leaderboard member earned their stars.
 *
 * @param part1 When the first star of each day was earned, by day.
 * @param part2 When the second star of each day was earned, by day.
 */
public record Member(Map<Integer, Instant> part1, Map<Integer, Instant> part2) {
}
