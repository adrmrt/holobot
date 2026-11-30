package dev.zawarudo.holo.commands.music;

import net.dv8tion.jda.api.entities.MessageEmbed;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LyricsCmdTest {

    @Test
    void fitDescription_keepsShortLyrics() {
        assertEquals("line 1\nline 2", LyricsCmd.fitDescription("line 1\nline 2"));
    }

    @Test
    void fitDescription_cutsLongLyricsAtLineBreak() {
        String line = "x".repeat(99) + "\n";
        String fitted = LyricsCmd.fitDescription(line.repeat(100));

        assertTrue(fitted.length() <= MessageEmbed.DESCRIPTION_MAX_LENGTH);
        assertTrue(fitted.endsWith("x\n[...]"), "cut at a line break, not mid-line");
    }
}
