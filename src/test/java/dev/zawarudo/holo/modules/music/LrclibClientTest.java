package dev.zawarudo.holo.modules.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import dev.zawarudo.holo.modules.music.LrclibClient.Lyrics;
import dev.zawarudo.holo.modules.music.LrclibClient.RateLimitedException;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LrclibClientTest {

    private static JsonArray results(String... artistTrackAlbumLyrics) {
        JsonArray array = new JsonArray();
        for (int i = 0; i < artistTrackAlbumLyrics.length; i += 4) {
            JsonObject result = new JsonObject();
            result.addProperty("artistName", artistTrackAlbumLyrics[i]);
            result.addProperty("trackName", artistTrackAlbumLyrics[i + 1]);
            result.addProperty("albumName", artistTrackAlbumLyrics[i + 2]);
            result.addProperty("plainLyrics", artistTrackAlbumLyrics[i + 3]);
            array.add(result);
        }
        return array;
    }

    // Shaped like real LRCLIB results: a cover first, a mislabeled upload, then the original twice
    private static final JsonArray BOHEMIAN_RHAPSODY = results(
        "Some Cover Band", "Bohemian Rhapsody", "Covers", "cover",
        "Bohemian Rhapsody - Queen", "Bohemian Rhapsody - Queen", "", "mislabeled",
        "Queen", "Bohemian Rhapsody", "A Night at the Opera", "original",
        "Queen", "Bohemian Rhapsody", "Greatest Hits", "original again",
        "Instrumental Band", "Bohemian Rhapsody", "", ""
    );

    @Test
    void bestMatch_prefersArtistNamedInQuery() {
        assertEquals("cover", LrclibClient.bestMatch("some cover band bohemian rhapsody", BOHEMIAN_RHAPSODY).orElseThrow().text());
    }

    @Test
    void bestMatch_withoutArtist_prefersArtistWithMostUploads() {
        Lyrics lyrics = LrclibClient.bestMatch("bohemian rhapsody", BOHEMIAN_RHAPSODY).orElseThrow();

        assertEquals(new Lyrics("Queen", "Bohemian Rhapsody", "original"), lyrics);
    }

    @Test
    void bestMatch_skipsArtistRepeatedInTitle() {
        // The query also contains the mislabeled upload's "artist", which comes before Queen
        assertEquals("Queen", LrclibClient.bestMatch("bohemian rhapsody queen", BOHEMIAN_RHAPSODY).orElseThrow().artist());
    }

    // A local server stands in for LRCLIB: it counts requests and answers with the queued statuses
    @Test
    void fetch_pacesRequests_andWaitsForRetryAfter() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        Deque<Integer> statuses = new ArrayDeque<>(List.of(200, 200, 429));
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            int status = statuses.poll();
            if (status == 429) {
                exchange.getResponseHeaders().add("Retry-After", "2");
            }
            byte[] body = (status == 200 ? "[]" : "{}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/search?q=song";

        try {
            long start = System.nanoTime();
            LrclibClient.fetch(url);
            LrclibClient.fetch(url);
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() >= 300, "the second request waits for the gap");

            Instant beforeLimit = Instant.now();
            Duration wait = Duration.between(beforeLimit, assertThrows(RateLimitedException.class, () -> LrclibClient.fetch(url)).getRetryAt());
            assertTrue(wait.toMillis() >= 2000 && wait.toMillis() <= 3500, "Retry-After of 2 s plus up to 30% jitter, was " + wait);

            assertThrows(RateLimitedException.class, () -> LrclibClient.fetch(url));
            assertEquals(3, requests.get(), "no request is sent while blocked");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void bestMatch_withoutLyrics_isEmpty() {
        assertTrue(LrclibClient.bestMatch("anything", results("Band", "Song", "Album", " ")).isEmpty());
        assertEquals(Optional.empty(), LrclibClient.bestMatch("anything", new JsonArray()));
    }
}
