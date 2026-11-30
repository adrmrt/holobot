package dev.zawarudo.holo.modules.music;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.zawarudo.holo.modules.music.LrclibClient.Lyrics;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void bestMatch_withoutLyrics_isEmpty() {
        assertTrue(LrclibClient.bestMatch("anything", results("Band", "Song", "Album", " ")).isEmpty());
        assertEquals(Optional.empty(), LrclibClient.bestMatch("anything", new JsonArray()));
    }
}
