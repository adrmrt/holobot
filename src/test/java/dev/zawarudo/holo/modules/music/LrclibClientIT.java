package dev.zawarudo.holo.modules.music;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class LrclibClientIT {

    // The last case only finds lyrics after retrying without "opening"
    @ParameterizedTest
    @CsvSource({
        "never gonna give you up, Rick Astley, Never Gonna Give You Up",
        "grandeur, Snow Man, Grandeur",
        "grandeur opening, Snow Man, Grandeur"
    })
    void search_findsOriginal(String query, String artist, String track) throws Exception {
        LrclibClient.Lyrics lyrics = LrclibClient.search(query).orElseThrow();

        assertEquals(artist, lyrics.artist());
        assertEquals(track, lyrics.track());
        assertFalse(lyrics.text().isBlank());
    }
}
