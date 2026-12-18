package dev.zawarudo.holo.modules.palworld;

import com.google.gson.JsonParseException;
import dev.zawarudo.holo.utils.HoloHttp;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.HttpStatusException;
import dev.zawarudo.holo.utils.exceptions.HttpTransportException;

/**
 * Loads Pal data from the PalSphere public datasets (https://palsphere.app/data).
 * PalSphere allows non-commercial use with attribution.
 */
public final class PalSphereClient {

    private static final String SPECIES_URL = "https://palsphere.app/data/v1/species.json";

    private static Paldeck paldeck;

    private PalSphereClient() {
    }

    /**
     * Returns the Paldeck. PalSphere has no per-Pal endpoint, so the first call downloads
     * the whole species dataset (about 1.4 MB) and later calls reuse it until the bot restarts.
     */
    public static synchronized Paldeck getPaldeck() throws APIException {
        if (paldeck == null) {
            paldeck = fetchPaldeck();
        }
        return paldeck;
    }

    private static Paldeck fetchPaldeck() throws APIException {
        Paldeck fetched;
        try {
            fetched = HoloHttp.getJson(SPECIES_URL, Paldeck.class);
        } catch (HttpStatusException | HttpTransportException | JsonParseException e) {
            throw new APIException("Could not load the PalSphere species dataset: " + SPECIES_URL, e);
        }
        if (fetched == null || fetched.species() == null) {
            throw new APIException("The PalSphere species dataset has no species: " + SPECIES_URL);
        }
        return fetched;
    }
}
