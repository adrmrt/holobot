package dev.zawarudo.holo.modules.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.zawarudo.holo.utils.HoloHttp;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.HttpStatusException;
import dev.zawarudo.holo.utils.exceptions.HttpTransportException;
import org.jetbrains.annotations.NotNull;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A wrapper for the <a href="https://lrclib.net/docs">LRCLIB API</a>, a free lyrics database that needs no API key.
 */
public final class LrclibClient {

    private static final String SEARCH_URL = "https://lrclib.net/api/search?q=";

    /**
     * Words people add to a search that no entry contains. LRCLIB only returns entries that match every word.
     */
    private static final Set<String> FILLER_WORDS = Set.of("opening", "ending", "op", "ed", "theme", "song", "lyrics",
        "anime", "ost", "official", "full", "version");

    private LrclibClient() {
    }

    public record Lyrics(@NotNull String artist, @NotNull String track, @NotNull String text) {
    }

    /**
     * Searches for the lyrics of a song.
     *
     * @param query The song title, ideally with the artist.
     * @return The best match, or empty if no result has lyrics.
     * @throws APIException If the request fails.
     */
    @NotNull
    public static Optional<Lyrics> search(@NotNull String query) throws APIException {
        Optional<Lyrics> lyrics = bestMatch(query, fetch(query));
        String withoutFiller = Arrays.stream(normalize(query).split(" "))
            .filter(word -> !FILLER_WORDS.contains(word))
            .collect(Collectors.joining(" "));
        if (lyrics.isEmpty() && !withoutFiller.isEmpty() && !withoutFiller.equals(normalize(query))) {
            lyrics = bestMatch(withoutFiller, fetch(withoutFiller));
        }
        return lyrics;
    }

    private static JsonArray fetch(String query) throws APIException {
        try {
            return HoloHttp.getJsonArray(SEARCH_URL + URLEncoder.encode(query, StandardCharsets.UTF_8));
        } catch (HttpStatusException | HttpTransportException ex) {
            throw new APIException("Failed to search LRCLIB for: " + query, ex);
        }
    }

    /**
     * Picks the best result with lyrics. LRCLIB returns crowdsourced uploads in no popularity order, so:
     * results that repeat their artist inside the title are mostly mislabeled uploads and lose;
     * an artist the query names wins; otherwise the artist with the most uploads of the title wins,
     * which is usually the original.
     */
    @NotNull
    static Optional<Lyrics> bestMatch(@NotNull String query, @NotNull JsonArray results) {
        List<Lyrics> withText = new ArrayList<>();
        for (JsonElement element : results) {
            JsonObject result = element.getAsJsonObject();
            String text = string(result, "plainLyrics");
            if (!text.isBlank()) {
                withText.add(new Lyrics(string(result, "artistName"), string(result, "trackName"), text.strip()));
            }
        }
        if (withText.isEmpty()) {
            return Optional.empty();
        }

        List<Lyrics> clean = orAll(withText.stream()
            .filter(lyrics -> !normalize(lyrics.artist()).isEmpty() && !containsWords(normalize(lyrics.track()), normalize(lyrics.artist())))
            .toList(), withText);

        String normalizedQuery = normalize(query);
        Optional<Lyrics> named = clean.stream()
            .filter(lyrics -> containsWords(normalizedQuery, normalize(lyrics.artist())))
            .findFirst();
        if (named.isPresent()) {
            return named;
        }

        List<Lyrics> titled = orAll(clean.stream()
            .filter(lyrics -> Arrays.stream(normalizedQuery.split(" ")).allMatch(word -> containsWords(normalize(lyrics.track()), word)))
            .toList(), clean);
        Map<String, Long> uploads = titled.stream()
            .collect(Collectors.groupingBy(lyrics -> normalize(lyrics.artist()), Collectors.counting()));
        long most = Collections.max(uploads.values());
        return titled.stream().filter(lyrics -> uploads.get(normalize(lyrics.artist())) == most).findFirst();
    }

    private static List<Lyrics> orAll(List<Lyrics> filtered, List<Lyrics> all) {
        return filtered.isEmpty() ? all : filtered;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").strip();
    }

    private static boolean containsWords(String text, String words) {
        return (" " + text + " ").contains(" " + words + " ");
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }
}
