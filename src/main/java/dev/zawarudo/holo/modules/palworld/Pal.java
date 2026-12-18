package dev.zawarudo.holo.modules.palworld;

import java.util.List;
import java.util.Locale;

/**
 * A Pal species from the PalSphere species dataset, with the fields the bot shows.
 */
public record Pal(
    String tribeKey,
    String displayName,
    boolean isInPaldeck,
    int zukanIndex,
    String zukanIndexSuffix,
    List<PalElement> elements,
    String size,
    Stats stats,
    List<WorkSuitability> workSuitability,
    PartnerSkill partnerSkill,
    String slug
) {

    /** The dataset calls the Attack stat {@code shotAttack}. */
    public record Stats(int hp, int shotAttack, int defense) {
    }

    public record WorkSuitability(String label, int level) {
    }

    public record PartnerSkill(String title, List<String> descriptionSections) {
    }

    /** Returns the Paldeck number, such as "37", or "37B" for a variant. */
    public String paldeckNumber() {
        return zukanIndex + zukanIndexSuffix;
    }

    public String pageUrl() {
        return "https://palsphere.app/pals/" + slug;
    }

    public String imageUrl() {
        return "https://palsphere.app/assets/pals-lg/" + tribeKey.toLowerCase(Locale.ROOT) + ".webp";
    }
}
