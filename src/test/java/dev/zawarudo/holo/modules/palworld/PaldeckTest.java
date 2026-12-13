package dev.zawarudo.holo.modules.palworld;

import com.google.gson.Gson;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaldeckTest {

    private static final String JSON = """
        {"gameVersion": "1.0.5", "species": [
          {"tribeKey": "SheepBall", "displayName": "Lamball", "isInPaldeck": true, "zukanIndex": 1, "zukanIndexSuffix": ""},
          {"tribeKey": "TentacleTurtle", "displayName": "Turtacle", "isInPaldeck": true, "zukanIndex": 37, "zukanIndexSuffix": ""},
          {"tribeKey": "TentacleTurtle_Ground", "displayName": "Turtacle Terra", "isInPaldeck": true, "zukanIndex": 37, "zukanIndexSuffix": "B"},
          {"tribeKey": "PinkKangaroo", "displayName": null, "isInPaldeck": false, "zukanIndex": -1, "zukanIndexSuffix": ""}
        ]}""";

    private final Paldeck paldeck = new Gson().fromJson(JSON, Paldeck.class);

    @ParameterizedTest
    @CsvSource({
        "Lamball, Lamball",
        "lamball, Lamball",
        "1, Lamball",
        "'#001', Lamball",
        "37, Turtacle",
        "37b, Turtacle Terra",
        "'#037B', Turtacle Terra",
        "turtacle-terra, Turtacle Terra",
        "TURTACLE TERRA, Turtacle Terra"
    })
    void find_matchesNameOrPaldeckNumber(String query, String expected) {
        assertEquals(expected, paldeck.find(query).orElseThrow().displayName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Lamb", "38", "37C", "-1", "0", "99999"})
    void find_returnsEmptyForUnknownPal(String query) {
        assertTrue(paldeck.find(query).isEmpty());
    }
}
