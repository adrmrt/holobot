package dev.zawarudo.holo.modules.aoc.data;

import com.google.gson.JsonObject;
import dev.zawarudo.holo.utils.HoloHttp;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.HttpStatusException;
import dev.zawarudo.holo.utils.exceptions.HttpTransportException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class AdventOfCodeClient {

    private static final String BASE_URL = "https://adventofcode.com";

    private AdventOfCodeClient() {
    }

    public static Leaderboard getLeaderboard(int year, int leaderboardId, String sessionKey) throws APIException {
        return parse(year, leaderboardId, fetchJson(year, leaderboardId, sessionKey), Instant.now());
    }

    static Leaderboard parse(int year, int leaderboardId, JsonObject json, Instant now) {
        int numDays = json.has("num_days") ? json.get("num_days").getAsInt() : 25;

        List<Member> members = json.getAsJsonObject("members").asMap().values().stream()
            .map(member -> parseMember(member.getAsJsonObject()))
            .toList();

        int unlockedDays = getUnlockedDays(year, numDays, now);
        return new Leaderboard(year, leaderboardId, countStars(members, numDays, unlockedDays), members);
    }

    private static Member parseMember(JsonObject json) {
        Map<Integer, Instant> part1 = new HashMap<>();
        Map<Integer, Instant> part2 = new HashMap<>();

        json.getAsJsonObject("completion_day_level").asMap().forEach((day, parts) -> {
            JsonObject partsJson = parts.getAsJsonObject();
            if (partsJson.has("1")) {
                part1.put(Integer.parseInt(day), starTime(partsJson.getAsJsonObject("1")));
            }
            if (partsJson.has("2")) {
                part2.put(Integer.parseInt(day), starTime(partsJson.getAsJsonObject("2")));
            }
        });

        return new Member(Map.copyOf(part1), Map.copyOf(part2));
    }

    private static Instant starTime(JsonObject star) {
        return Instant.ofEpochSecond(star.get("get_star_ts").getAsLong());
    }

    private static List<AdventDay> countStars(List<Member> members, int numDays, int unlockedDays) {
        List<AdventDay> days = new ArrayList<>();

        for (int day = 1; day <= numDays; day++) {
            if (day > unlockedDays) {
                days.add(new AdventDay(day, 0, 0, 0));
                continue;
            }

            int goldCount = 0;
            int silverCount = 0;
            int grayCount = 0;

            for (Member member : members) {
                if (member.part2().containsKey(day)) {
                    goldCount++;
                } else if (member.part1().containsKey(day)) {
                    silverCount++;
                } else {
                    grayCount++;
                }
            }
            days.add(new AdventDay(day, goldCount, silverCount, grayCount));
        }
        return days;
    }

    static int getUnlockedDays(int year, int numDays, Instant now) {
        long elapsedDays = Math.floorDiv(Duration.between(Leaderboard.unlockTime(year, 1), now).toSeconds(), 86400);
        return Math.clamp(elapsedDays + 1, 0, numDays);
    }

    private static JsonObject fetchJson(int year, int leaderboardId, String sessionKey) throws APIException {
        String url = String.format("%s/%d/leaderboard/private/view/%d.json", BASE_URL, year, leaderboardId);

        Map<String, String> headers = Map.of(
            "Cookie", "session=" + sessionKey,
            "Accept", "application/json"
        );

        try {
            return HoloHttp.getJsonObject(url, headers);
        } catch (HttpStatusException ex) {
            // AoC answers an unknown (e.g. expired) session with 500 and a missing or unauthorized one with 400
            if (ex.getStatusCode() == 400 || ex.getStatusCode() == 500) {
                throw new APIException("AoC rejected the session token (HTTP " + ex.getStatusCode() + "), it has probably expired. Update AOC_TOKEN.", ex);
            }
            throw new APIException("AoC request failed (HTTP " + ex.getStatusCode() + "): " + ex.getMessage(), ex);
        } catch (HttpTransportException ex) {
            throw new APIException("I/O error while contacting the AOC website.", ex);
        }
    }
}
