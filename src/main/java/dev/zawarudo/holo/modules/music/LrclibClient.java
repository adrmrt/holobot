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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * A wrapper for the <a href="https://lrclib.net/docs">LRCLIB API</a>, a free lyrics database that needs no API key.
 */
public final class LrclibClient {

    private static final String SEARCH_URL = "https://lrclib.net/api/search?q=";

    /**
     * LRCLIB asks clients to send requests one at a time, with a short delay in between.
     */
    private static final Duration REQUEST_GAP = Duration.ofMillis(300);

    /**
     * Used for a 429 or 503 without a {@code Retry-After}, which the network edge may send under heavy load.
     */
    private static final Duration DEFAULT_RETRY_AFTER = Duration.ofSeconds(60);

    private static Instant lastRequest = Instant.EPOCH;
    private static Instant blockedUntil = Instant.EPOCH;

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
     * Thrown instead of sending a request while LRCLIB's {@code Retry-After} from a 429 or 503 has not passed.
     */
    public static final class RateLimitedException extends APIException {

        private final Instant retryAt;

        RateLimitedException(Instant retryAt) {
            super("LRCLIB is rate limiting requests until " + retryAt);
            this.retryAt = retryAt;
        }

        public Instant getRetryAt() {
            return retryAt;
        }
    }

    /**
     * Searches for the lyrics of a song.
     *
     * @param query The song title, ideally with the artist.
     * @return The best match, or empty if no result has lyrics.
     * @throws RateLimitedException If LRCLIB asked to wait before the next request.
     * @throws APIException          If the request fails.
     */
    @NotNull
    public static Optional<Lyrics> search(@NotNull String query) throws APIException {
        Optional<Lyrics> lyrics = bestMatch(query, fetch(SEARCH_URL + URLEncoder.encode(query, StandardCharsets.UTF_8)));
        String withoutFiller = Arrays.stream(normalize(query).split(" "))
            .filter(word -> !FILLER_WORDS.contains(word))
            .collect(Collectors.joining(" "));
        if (lyrics.isEmpty() && !withoutFiller.isEmpty() && !withoutFiller.equals(normalize(query))) {
            lyrics = bestMatch(withoutFiller, fetch(SEARCH_URL + URLEncoder.encode(withoutFiller, StandardCharsets.UTF_8)));
        }
        return lyrics;
    }

    /**
     * Sends one request at a time, as LRCLIB asks, and none at all until a {@code Retry-After} has passed.
     */
    static synchronized JsonArray fetch(String url) throws APIException {
        if (Instant.now().isBefore(blockedUntil)) {
            throw new RateLimitedException(blockedUntil);
        }
        try {
            Duration sinceLast = Duration.between(lastRequest, Instant.now());
            if (sinceLast.compareTo(REQUEST_GAP) < 0) {
                Thread.sleep(REQUEST_GAP.minus(sinceLast));
            }
            return HoloHttp.getJsonArray(url);
        } catch (HttpStatusException ex) {
            if (ex.getStatusCode() == 429 || ex.getStatusCode() == 503) {
                Duration retryAfter = Objects.requireNonNullElse(ex.getRetryAfter(), DEFAULT_RETRY_AFTER);
                // Up to 30% jitter, as LRCLIB asks, so throttled clients don't all retry at once
                long jitterPercent = ThreadLocalRandom.current().nextLong(31);
                blockedUntil = Instant.now().plus(retryAfter.plus(retryAfter.multipliedBy(jitterPercent).dividedBy(100)));
                throw new RateLimitedException(blockedUntil);
            }
            throw new APIException("LRCLIB request failed: " + url, ex);
        } catch (HttpTransportException ex) {
            throw new APIException("LRCLIB request failed: " + url, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new APIException("Interrupted while waiting to request LRCLIB", ex);
        } finally {
            lastRequest = Instant.now();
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
