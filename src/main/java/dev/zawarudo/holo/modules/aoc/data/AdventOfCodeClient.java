package dev.zawarudo.holo.modules.aoc.data;

import com.google.gson.JsonObject;
import dev.zawarudo.holo.utils.HoloHttp;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.HttpStatusException;
import dev.zawarudo.holo.utils.exceptions.HttpTransportException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AdventOfCodeClient {

    private static final String BASE_URL = "https://adventofcode.com";

    private AdventOfCodeClient() {
    }

    public static Leaderboard getLeaderboard(int year, int leaderboardId, String sessionKey) throws APIException {
        JsonObject json = fetchJson(year, leaderboardId, sessionKey);
        int numDays = json.has("num_days") ? json.get("num_days").getAsInt() : 25;

        List<JsonObject> completions = json.getAsJsonObject("members").asMap().values().stream()
            .map(member -> member.getAsJsonObject().getAsJsonObject("completion_day_level"))
            .toList();

        int unlockedDays = getUnlockedDays(year, numDays, Instant.now());
        return new Leaderboard(year, leaderboardId, completions.size(), parseData(completions, numDays, unlockedDays));
    }

    private static List<AdventDay> parseData(List<JsonObject> completions, int numDays, int unlockedDays) {
        List<AdventDay> days = new ArrayList<>();

        for (int dayIndex = 1; dayIndex <= numDays; dayIndex++) {
            if (dayIndex > unlockedDays) {
                days.add(new AdventDay(dayIndex, 0, 0, 0));
                continue;
            }

            String day = String.valueOf(dayIndex);
            int goldCount = 0;
            int silverCount = 0;
            int grayCount = 0;

            for (JsonObject completion : completions) {
                if (!completion.has(day)) {
                    grayCount++;
                } else if (completion.getAsJsonObject(day).has("2")) {
                    goldCount++;
                } else {
                    silverCount++;
                }
            }
            days.add(new AdventDay(dayIndex, goldCount, silverCount, grayCount));
        }
        return days;
    }

    /**
     * Day N unlocks on December N at midnight EST (UTC-5).
     */
    static int getUnlockedDays(int year, int numDays, Instant now) {
        Instant day1 = LocalDate.of(year, 12, 1).atStartOfDay(ZoneOffset.ofHours(-5)).toInstant();
        long elapsedDays = Math.floorDiv(Duration.between(day1, now).toSeconds(), 86400);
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
