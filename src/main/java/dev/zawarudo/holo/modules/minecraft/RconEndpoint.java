package dev.zawarudo.holo.modules.minecraft;

import org.jspecify.annotations.NonNull;

import java.util.Locale;
import java.util.Optional;

/**
 * RCON access to one Minecraft server. The bot owner sets it up in an {@code MC_RCON_*} variable of the
 * form {@code <address> <RCON port> <password>}, where the address is the one that {@code mc list} shows.
 */
public record RconEndpoint(String address, int port, String password) {

    /**
     * Returns empty if the value is malformed. Never log the value, because it holds the password.
     */
    public static Optional<RconEndpoint> parse(String value) {
        String[] parts = value.strip().split("\\s+", 3);
        if (parts.length != 3) {
            return Optional.empty();
        }

        int port;
        try {
            port = Integer.parseInt(parts[1]);
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
        if (port < 1 || port > 65_535) {
            return Optional.empty();
        }

        // Same form as MinecraftServer#address, which leaves the default port out
        String address = parts[0].toLowerCase(Locale.ROOT);
        String defaultPort = ":" + MinecraftServer.DEFAULT_PORT;
        if (address.endsWith(defaultPort)) {
            address = address.substring(0, address.length() - defaultPort.length());
        }
        return Optional.of(new RconEndpoint(address, port, parts[2]));
    }

    /**
     * The host that RCON connects to: the address without its port.
     */
    public String host() {
        int colon = address.lastIndexOf(':');
        return colon < 0 ? address : address.substring(0, colon);
    }

    @Override
    public @NonNull String toString() {
        return "RconEndpoint[address=" + address + ", port=" + port + "]";
    }
}
