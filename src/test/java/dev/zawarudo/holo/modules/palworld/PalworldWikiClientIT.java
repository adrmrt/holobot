package dev.zawarudo.holo.modules.palworld;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PalworldWikiClientIT {

    @Test
    @Timeout(15)
    void getPaldeckEntry_readsEntryFromWiki() throws Exception {
        String entry = PalworldWikiClient.getPaldeckEntry("Lamball").orElseThrow();

        assertTrue(entry.startsWith("A walk up a hill"), entry);
    }

    @Test
    @Timeout(15)
    void getPaldeckEntry_returnsEmptyForMissingPage() throws Exception {
        assertTrue(PalworldWikiClient.getPaldeckEntry("Not A Real Pal Page").isEmpty());
    }
}
