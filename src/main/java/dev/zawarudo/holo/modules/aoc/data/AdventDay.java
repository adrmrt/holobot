package dev.zawarudo.holo.modules.aoc.data;

/**
 * Represents a single day of the Advent of Code.
 *
 * @param day         The day of the Advent of Code.
 * @param goldCount   The number of people who have completed both tasks of the day.
 * @param silverCount The number of people who have completed the first task of the day.
 * @param grayCount   The number of people who have not solved any tasks.
 */
public record AdventDay(int day, int goldCount, int silverCount, int grayCount) {
}
