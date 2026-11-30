package dev.zawarudo.holo.modules.aoc.data;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/**
 * A private leaderboard of one Advent of Code event.
 *
 * @param year    The year of the event.
 * @param id      The ID of the leaderboard.
 * @param days    One entry per puzzle day of the event (25 until 2024, 12 since 2025).
 *                Days that are not unlocked yet have all counts set to 0.
 * @param members All leaderboard members, including those without stars.
 */
public record Leaderboard(int year, int id, List<AdventDay> days, List<Member> members) {

    /**
     * AoC's time zone: puzzles unlock at midnight EST (UTC-5).
     */
    public static final ZoneOffset AOC_ZONE = ZoneOffset.ofHours(-5);

    public int participants() {
        return members.size();
    }

    /**
     * Day N unlocks on December N at midnight EST.
     */
    public static Instant unlockTime(int year, int day) {
        return LocalDate.of(year, 12, day).atStartOfDay(AOC_ZONE).toInstant();
    }
}
