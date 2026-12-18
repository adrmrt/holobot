package dev.zawarudo.holo.modules.palworld;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The wikitext samples are trimmed from real Palworld Wiki pages. */
class PalworldWikiClientTest {

    @Test
    void extractEntry_returnsPlainEntryAfterInfobox() {
        String wikitext = "{{Pal\n|no = 001\n|ele1 = Neutral\n}}\n{{Palpedia|A walk up a hill tends to end with this Pal tumbling back down.}}\n'''Lamball''' is a Pal.";

        assertEquals("A walk up a hill tends to end with this Pal tumbling back down.",
            PalworldWikiClient.extractEntry(wikitext).orElseThrow());
    }

    @Test
    void extractEntry_stripsLinksAndTemplates() {
        String wikitext = "{{Palpedia|Don't be fooled by this [[Pal|Pal's]] fluffy look. It's friendly with [[Cinnamoth]]"
            + " despite the {{i|Free Pal Alliance}}.}}";

        assertEquals("Don't be fooled by this Pal's fluffy look. It's friendly with Cinnamoth despite the Free Pal Alliance.",
            PalworldWikiClient.extractEntry(wikitext).orElseThrow());
    }

    @Test
    void extractEntry_turnsBreaksIntoLines() {
        String wikitext = "{{Palpedia|The sight of anything round gives it an urge to punch it.<br/> For Bastigor the toughest challenge,<br/><br/>is making a snowman.}}";

        assertEquals("The sight of anything round gives it an urge to punch it.\nFor Bastigor the toughest challenge,\n\nis making a snowman.",
            PalworldWikiClient.extractEntry(wikitext).orElseThrow());
    }

    @Test
    void extractEntry_readsPaldeckAlias() {
        assertEquals("A Pal that likes the rain.",
            PalworldWikiClient.extractEntry("{{paldeck|A Pal that likes the rain.}}").orElseThrow());
    }

    @Test
    void extractEntry_keepsNowikiTextAsIs() {
        String wikitext = "{{Palpedia|<nowiki>-Locate entity |Supersonic Dragon| by <://Error_Code:126DC> years.</nowiki>}}";

        assertEquals("-Locate entity |Supersonic Dragon| by <://Error_Code:126DC> years.",
            PalworldWikiClient.extractEntry(wikitext).orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{{Palpedia}}", "{{Palpedia|}}", "{{Palpedia| }}", "'''Lamball''' is a Pal."})
    void extractEntry_returnsEmptyWithoutEntry(String wikitext) {
        assertTrue(PalworldWikiClient.extractEntry(wikitext).isEmpty());
    }
}
