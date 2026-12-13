package dev.zawarudo.holo.modules.palworld;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The PalSphere species dataset and the game version it was extracted from.
 * The dataset also holds species that aren't in the Paldeck, such as bosses; {@link #find} skips them.
 */
public record Paldeck(String gameVersion, List<Pal> species) {

    private static final Pattern NUMBER = Pattern.compile("#?0*(\\d{1,4})([a-z]?)", Pattern.CASE_INSENSITIVE);

    /**
     * Finds a Pal by its name or Paldeck number, such as "Turtacle Terra", "37" or "#037B".
     * Names ignore case, spaces and punctuation.
     */
    public Optional<Pal> find(String query) {
        Matcher m = NUMBER.matcher(query.strip());
        Predicate<Pal> matches;
        if (m.matches()) {
            int number = Integer.parseInt(m.group(1));
            String suffix = m.group(2);
            matches = pal -> pal.zukanIndex() == number && suffix.equalsIgnoreCase(pal.zukanIndexSuffix());
        } else {
            String name = normalize(query);
            matches = pal -> normalize(pal.displayName()).equals(name);
        }
        return species.stream()
            .filter(pal -> pal.isInPaldeck() && pal.displayName() != null)
            .filter(matches)
            .findFirst();
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
