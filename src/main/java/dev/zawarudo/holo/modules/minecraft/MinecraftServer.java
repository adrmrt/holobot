package dev.zawarudo.holo.modules.minecraft;

/**
 * A Minecraft server that a guild configured for the {@code mc} command.
 * An empty name marks the guild's unnamed server.
 */
public record MinecraftServer(long guildId, String name, String host, int port) {

    public static final int DEFAULT_PORT = 25565;

    /**
     * Returns the address as players type it, with the port only when it isn't the default.
     */
    public String address() {
        return port == DEFAULT_PORT ? host : host + ":" + port;
    }

    /**
     * Returns the name, or the address for the unnamed server.
     */
    public String displayName() {
        return name.isEmpty() ? address() : name;
    }
}
