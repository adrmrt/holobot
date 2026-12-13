package dev.zawarudo.holo.modules.palworld;

import com.google.gson.annotations.SerializedName;

import java.awt.*;

/**
 * A Pal element with the name the game shows, an emoji and an embed color.
 * {@link SerializedName} holds the element's name in the PalSphere dataset.
 */
public enum PalElement {
    @SerializedName("Normal") NEUTRAL("Neutral", "⚪", new Color(217, 203, 176)),
    @SerializedName("Fire") FIRE("Fire", "🔥", new Color(240, 78, 35)),
    @SerializedName("Water") WATER("Water", "💧", new Color(30, 136, 229)),
    @SerializedName("Leaf") GRASS("Grass", "🌿", new Color(92, 179, 56)),
    @SerializedName("Electricity") ELECTRIC("Electric", "⚡", new Color(246, 206, 44)),
    @SerializedName("Ice") ICE("Ice", "❄️", new Color(111, 211, 242)),
    @SerializedName("Earth") GROUND("Ground", "🪨", new Color(156, 107, 48)),
    @SerializedName("Dark") DARK("Dark", "🌙", new Color(122, 31, 61)),
    @SerializedName("Dragon") DRAGON("Dragon", "🐉", new Color(155, 89, 208));

    private final String displayName;
    private final String emoji;
    private final Color color;

    PalElement(String displayName, String emoji, Color color) {
        this.displayName = displayName;
        this.emoji = emoji;
        this.color = color;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getEmoji() {
        return emoji;
    }

    public Color getColor() {
        return color;
    }
}
