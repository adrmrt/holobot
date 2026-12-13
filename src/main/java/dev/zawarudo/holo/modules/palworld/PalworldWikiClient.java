package dev.zawarudo.holo.modules.palworld;

import com.google.gson.JsonParseException;
import dev.zawarudo.holo.utils.HoloHttp;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.HttpStatusException;
import dev.zawarudo.holo.utils.exceptions.HttpTransportException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Paldeck entries from the Palworld Wiki (https://palworld.wiki.gg), which is licensed CC BY-SA 4.0.
 */
public final class PalworldWikiClient {

    /** Fetches the wikitext of a page's intro, which holds the Paldeck entry. */
    private static final String PARSE_URL = "https://palworld.wiki.gg/api.php?action=parse&prop=wikitext&section=0"
        + "&redirects=1&format=json&formatversion=2&page=";

    /**
     * A Paldeck entry is {@code {{Palpedia|text}}} or its alias {@code {{Paldeck|text}}}.
     * The text may hold one level of nested templates, such as {@code {{i|Free Pal Alliance}}}.
     */
    private static final Pattern ENTRY = Pattern.compile(
        "\\{\\{\\s*pal(?:pedia|deck)\\s*\\|((?:[^{}]|\\{\\{[^{}]*}})*)}}", Pattern.CASE_INSENSITIVE);
    /** {@code {{i|Name}}} becomes its last parameter, {@code Name}. */
    private static final Pattern TEMPLATE = Pattern.compile("\\{\\{[^{}]*\\|([^{}|]*)}}");
    /** {@code [[Page|Label]]} becomes {@code Label}, and {@code [[Page]]} becomes {@code Page}. */
    private static final Pattern LINK = Pattern.compile("\\[\\[(?:[^\\[\\]|]*\\|)?([^\\[\\]]*)]]");
    private static final Pattern LINE_BREAK = Pattern.compile("\\s*<br\\s*/?>\\s*");
    private static final Pattern NOWIKI = Pattern.compile("</?nowiki>");

    private record ParseResponse(Parse parse, Error error) {
        private record Parse(String wikitext) {
        }

        private record Error(String code) {
        }
    }

    private PalworldWikiClient() {
    }

    /**
     * Returns the Paldeck entry from the wiki page with the Pal's name, or an empty
     * {@link Optional} if the page doesn't exist or has no entry.
     */
    public static Optional<String> getPaldeckEntry(String palName) throws APIException {
        String url = PARSE_URL + URLEncoder.encode(palName, StandardCharsets.UTF_8);
        ParseResponse response;
        try {
            response = HoloHttp.getJson(url, ParseResponse.class);
        } catch (HttpStatusException | HttpTransportException | JsonParseException e) {
            throw new APIException("Could not load the Palworld Wiki page: " + url, e);
        }

        if (response != null && response.parse() != null && response.parse().wikitext() != null) {
            return extractEntry(response.parse().wikitext());
        }
        if (response != null && response.error() != null && "missingtitle".equals(response.error().code())) {
            return Optional.empty();
        }
        throw new APIException("Unexpected response from the Palworld Wiki: " + url);
    }

    /** Returns the Paldeck entry in the given wikitext as plain text with line breaks. */
    static Optional<String> extractEntry(String wikitext) {
        Matcher m = ENTRY.matcher(wikitext);
        if (!m.find()) {
            return Optional.empty();
        }
        String entry = TEMPLATE.matcher(m.group(1)).replaceAll("$1");
        entry = LINK.matcher(entry).replaceAll("$1");
        entry = LINE_BREAK.matcher(entry).replaceAll("\n");
        entry = NOWIKI.matcher(entry).replaceAll("").strip();
        return entry.isEmpty() ? Optional.empty() : Optional.of(entry);
    }
}
