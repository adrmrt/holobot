package dev.zawarudo.holo.modules.palworld;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PalSphereClientIT {

    @Test
    @Timeout(30)
    void getPaldeck_mapsFields() throws Exception {
        Paldeck paldeck = PalSphereClient.getPaldeck();
        Pal lamball = paldeck.find("1").orElseThrow();

        assertNotNull(paldeck.gameVersion());
        assertEquals("Lamball", lamball.displayName());
        assertEquals(List.of(PalElement.NEUTRAL), lamball.elements());
        assertTrue(lamball.stats().hp() > 0);
        assertFalse(lamball.workSuitability().isEmpty());
        assertNotNull(lamball.partnerSkill().title());
        assertEquals("https://palsphere.app/assets/pals-lg/sheepball.webp", lamball.imageUrl());
    }
}
