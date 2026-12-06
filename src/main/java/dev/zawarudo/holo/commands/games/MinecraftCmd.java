package dev.zawarudo.holo.commands.games;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.database.dao.MinecraftServerDao;
import dev.zawarudo.holo.modules.minecraft.MinecraftServer;
import dev.zawarudo.holo.modules.minecraft.MinecraftServerClient;
import dev.zawarudo.holo.modules.minecraft.RconClient;
import dev.zawarudo.holo.modules.minecraft.RconEndpoint;
import dev.zawarudo.holo.utils.Formatter;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.lenni0451.mcping.responses.MCPingResponse;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@CommandInfo(name = "mc",
    description = "Shows the live status of a Minecraft server configured for this server, and its TPS where the bot owner "
        + "has set up RCON. Admins add and remove the servers.",
    usage = "[name] | list | tps [name] | add <host[:port]> [name] | remove [name]",
    example = "add play.example.com:25566 survival",
    alias = {"minecraft"},
    category = CommandCategory.GAMES)
public class MinecraftCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(MinecraftCmd.class);

    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,32}");
    private static final Pattern HOST = Pattern.compile("[a-z0-9._-]+");
    private static final Set<String> SUBCOMMANDS = Set.of("list", "tps", "add", "remove");
    private static final String TPS_COMMAND = "spark tps";

    private final MinecraftServerDao dao;
    private final MinecraftServerClient client = new MinecraftServerClient();
    private final RconClient rconClient = new RconClient();

    public MinecraftCmd(MinecraftServerDao dao) {
        this.dao = dao;
    }

    @Override
    public void execute(@NotNull CommandContext ctx) {
        String first = ctx.arg(0).orElse("").toLowerCase(Locale.ROOT);
        switch (first) {
            case "list" -> loadServers(ctx).ifPresent(servers -> showList(ctx, servers));
            case "add" -> add(ctx);
            case "remove" -> remove(ctx);
            case "tps" -> loadServers(ctx)
                .flatMap(servers -> selectServer(ctx, servers, ctx.arg(1).orElse("").toLowerCase(Locale.ROOT)))
                .ifPresent(server -> showTps(ctx, server));
            default -> loadServers(ctx)
                .flatMap(servers -> selectServer(ctx, servers, first))
                .ifPresent(server -> ping(ctx, server));
        }
    }

    /**
     * Parses the arguments of {@code mc add}. Returns empty if the address or the name is invalid.
     */
    static Optional<MinecraftServer> parseServer(long guildId, String address, String rawName) {
        String name = rawName.toLowerCase(Locale.ROOT);
        if (!name.isEmpty() && (!NAME.matcher(name).matches() || SUBCOMMANDS.contains(name))) {
            return Optional.empty();
        }

        String host = address.toLowerCase(Locale.ROOT);
        int port = MinecraftServer.DEFAULT_PORT;
        int colon = host.lastIndexOf(':');
        if (colon >= 0) {
            try {
                port = Integer.parseInt(host.substring(colon + 1));
            } catch (NumberFormatException _) {
                return Optional.empty();
            }
            host = host.substring(0, colon);
        }
        if (!HOST.matcher(host).matches() || port < 1 || port > 65_535) {
            return Optional.empty();
        }
        return Optional.of(new MinecraftServer(guildId, name, host, port));
    }

    /**
     * Returns the server that a bare {@code mc} shows: the only server, otherwise the unnamed one.
     */
    static Optional<MinecraftServer> defaultServer(List<MinecraftServer> servers) {
        if (servers.size() == 1) {
            return Optional.of(servers.getFirst());
        }
        return servers.stream().filter(s -> s.name().isEmpty()).findFirst();
    }

    /**
     * Returns the server that a subcommand acts on. If there is none, tells the user why and returns empty.
     */
    private Optional<MinecraftServer> selectServer(CommandContext ctx, List<MinecraftServer> servers, String name) {
        if (servers.isEmpty()) {
            reportNoServers(ctx);
            return Optional.empty();
        }

        Optional<MinecraftServer> server = name.isEmpty()
            ? defaultServer(servers)
            : servers.stream().filter(s -> s.name().equals(name)).findFirst();
        if (server.isEmpty() && name.isEmpty()) {
            showList(ctx, servers);
        } else if (server.isEmpty()) {
            ctx.reply().errorEmbed("There is no Minecraft server named `" + name + "`. See all servers with "
                + usage(ctx, "list"));
        }
        return server;
    }

    private void showTps(CommandContext ctx, MinecraftServer server) {
        RconEndpoint rcon = rconEndpoints().get(server.address());
        if (rcon == null) {
            ctx.reply().errorEmbed("TPS is not available for the Minecraft server `" + server.displayName()
                + "`. The bot owner has not set up RCON for it.");
            return;
        }
        ctx.reply().typing();

        String response;
        try {
            response = rconClient.sendCommand(rcon.host(), rcon.port(), rcon.password(), TPS_COMMAND);
        } catch (IOException ex) {
            ctx.reply().errorEmbed("Could not reach the RCON of the Minecraft server `" + server.displayName()
                + "`. It may be offline.");
            LOGGER.warn("Failed to run '{}' over RCON on {}.", TPS_COMMAND, server.address(), ex);
            return;
        }
        if (response.isBlank()) {
            ctx.reply().errorEmbed("The Minecraft server `" + server.displayName()
                + "` returned no TPS data. It may not have spark installed.");
            return;
        }

        String text = Formatter.truncate(stripColorCodes(response), MessageEmbed.DESCRIPTION_MAX_LENGTH - 10);
        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(server.displayName() + " TPS")
            .setColor(getEmbedColor())
            .setDescription(Formatter.asCodeBlock(text));
        ctx.invocation().deleteInvokeIfPossible();
        ctx.reply().embed(builder.build(), ResponseLifetime.STATUS);
    }

    /**
     * Console output uses legacy color codes, which Discord doesn't render.
     */
    static String stripColorCodes(String text) {
        return text.replaceAll("(?i)§[0-9a-fk-orx]", "");
    }

    private static Map<String, RconEndpoint> rconEndpoints() {
        return Bootstrap.holo.getConfig().getMinecraftRcon();
    }

    private void ping(CommandContext ctx, MinecraftServer server) {
        ctx.reply().typing();

        MCPingResponse response;
        try {
            response = client.ping(server.host(), server.port());
        } catch (IllegalArgumentException ex) {
            ctx.reply().errorEmbed("`" + server.address() + "` points to a private network, so I won't ping it.");
            LOGGER.warn("Refused to ping the Minecraft server {}.", server.address(), ex);
            return;
        } catch (RuntimeException ex) {
            ctx.reply().errorEmbed("Could not reach the Minecraft server `" + server.displayName() + "`. It may be offline.");
            LOGGER.warn("Failed to ping the Minecraft server {}.", server.address(), ex);
            return;
        }

        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle(server.displayName() + " Server Status");
        builder.setColor(getEmbedColor());

        String motd = extractMotd(response.description);
        if (!motd.isBlank()) {
            builder.setDescription(Formatter.truncate(motd, MessageEmbed.DESCRIPTION_MAX_LENGTH));
        }

        List<String> onlinePlayers = onlinePlayerNames(response);
        int online = response.players != null ? response.players.online : 0;
        int max = response.players != null ? response.players.max : 0;
        builder.addField("Address", Formatter.asCodeBlock(server.address()), false);
        builder.addField("Players", online + " / " + max, true);
        builder.addField("Version", response.version != null ? response.version.name : "Unknown", true);
        builder.addField("Ping", response.getPing() + " ms", true);
        String modded = moddedLabel(response);
        if (modded != null) {
            builder.addField("Modded", modded, true);
        }

        if (!onlinePlayers.isEmpty()) {
            builder.addField("Online now", String.join("\n", onlinePlayers), false);
        }

        ctx.invocation().deleteInvokeIfPossible();
        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void showList(CommandContext ctx, List<MinecraftServer> servers) {
        if (servers.isEmpty()) {
            reportNoServers(ctx);
            return;
        }

        Map<String, RconEndpoint> rcon = rconEndpoints();
        String lines = servers.stream()
            .map(s -> (s.name().isEmpty()
                ? "`" + s.address() + "` (unnamed)"
                : "**" + s.name() + "** - `" + s.address() + "`")
                + (rcon.containsKey(s.address()) ? " - TPS available" : ""))
            .collect(Collectors.joining("\n"));
        String tip = servers.stream().anyMatch(s -> rcon.containsKey(s.address()))
            ? "See a server's live status or TPS with:\n"
                + Formatter.asCodeBlock(command(ctx, "<name>") + "\n" + command(ctx, "tps <name>"))
            : "See a server's live status with:\n" + Formatter.asCodeBlock(command(ctx, "<name>"));

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Minecraft Servers")
            .setColor(getEmbedColor())
            .setDescription(lines + "\n\n" + tip);
        ctx.reply().embed(builder);
    }

    private void add(CommandContext ctx) {
        if (!isAdmin(ctx)) {
            ctx.reply().errorEmbed("Only server admins can add Minecraft servers.");
            return;
        }

        Optional<MinecraftServer> parsed = ctx.argCount() == 2 || ctx.argCount() == 3
            ? parseServer(ctx.guildIdOrZero(), ctx.args().get(1), ctx.arg(2).orElse(""))
            : Optional.empty();
        if (parsed.isEmpty()) {
            ctx.reply().errorEmbed("Usage:\n" + Formatter.asCodeBlock(command(ctx, "add <host[:port]> [name]")) + "\n"
                + "A name has up to 32 lowercase letters, digits, hyphens or underscores, "
                + "and can't be \"list\", \"tps\", \"add\" or \"remove\".");
            return;
        }
        MinecraftServer server = parsed.get();

        boolean added;
        try {
            added = dao.insert(server);
        } catch (SQLException ex) {
            reportDatabaseError(ctx, ex);
            return;
        }
        if (!added) {
            ctx.reply().errorEmbed((server.name().isEmpty()
                ? "There already is an unnamed Minecraft server here."
                : "There already is a Minecraft server with that name here.")
                + " Pick another name, or remove it first with:\n"
                + Formatter.asCodeBlock(command(ctx, "remove " + server.name())));
            return;
        }

        ctx.invocation().deleteInvokeIfPossible();
        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Minecraft Server Added")
            .setColor(getEmbedColor())
            .addField("Address", Formatter.asCodeBlock(server.address()), false)
            .addField("Status command", Formatter.asCodeBlock(command(ctx, server.name())), false);
        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);
    }

    private void remove(CommandContext ctx) {
        if (!isAdmin(ctx)) {
            ctx.reply().errorEmbed("Only server admins can remove Minecraft servers.");
            return;
        }

        String name = ctx.arg(1).orElse("").toLowerCase(Locale.ROOT);
        String label = name.isEmpty() ? "unnamed Minecraft server" : "Minecraft server named `" + name + "`";

        boolean removed;
        try {
            removed = dao.delete(ctx.guildIdOrZero(), name);
        } catch (SQLException ex) {
            reportDatabaseError(ctx, ex);
            return;
        }
        if (!removed) {
            ctx.reply().errorEmbed("There is no " + label + " here. See all servers with "
                + usage(ctx, "list"));
            return;
        }

        ctx.invocation().deleteInvokeIfPossible();
        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Minecraft Server Removed")
            .setColor(getEmbedColor())
            .setDescription("Removed the " + label + ".");
        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);
    }

    private Optional<List<MinecraftServer>> loadServers(CommandContext ctx) {
        try {
            return Optional.of(dao.findByGuild(ctx.guildIdOrZero()));
        } catch (SQLException ex) {
            reportDatabaseError(ctx, ex);
            return Optional.empty();
        }
    }

    private boolean isAdmin(CommandContext ctx) {
        return ctx.isGuildAdmin() || ctx.isBotOwner();
    }

    private void reportNoServers(CommandContext ctx) {
        ctx.reply().errorEmbed("No Minecraft server is configured here yet. An admin can add one with "
            + usage(ctx, "add <host[:port]> [name]"));
    }

    private void reportDatabaseError(CommandContext ctx, SQLException ex) {
        ctx.reply().errorEmbed("Something went wrong while accessing the Minecraft servers in the database. Please try again later.");
        LOGGER.error("Failed to access the Minecraft servers in the database.", ex);
    }

    private String command(CommandContext ctx, String subcommand) {
        return (ctx.prefix().orElse("") + getName() + " " + subcommand).strip();
    }

    private String usage(CommandContext ctx, String subcommand) {
        return "`" + command(ctx, subcommand) + "`";
    }

    /**
     * Modern servers send the MOTD as a chat-component object (e.g. {@code {"text": "..."}})
     * rather than plain text. Extracts the readable text either way, without the color codes and the
     * spaces that servers use to center a line.
     */
    static String extractMotd(String rawDescription) {
        if (rawDescription == null || rawDescription.isBlank()) {
            return "";
        }
        String text = rawDescription;
        try {
            JsonElement element = JsonParser.parseString(rawDescription);
            if (element.isJsonObject() && element.getAsJsonObject().has("text")) {
                text = element.getAsJsonObject().get("text").getAsString();
            }
        } catch (JsonSyntaxException ignored) {
            // Not JSON, i.e. already plain text - used as is below.
        }
        return stripColorCodes(text).lines().map(String::strip).collect(Collectors.joining("\n")).strip();
    }

    private List<String> onlinePlayerNames(MCPingResponse response) {
        if (response.players == null || response.players.sample == null) {
            return List.of();
        }
        return Arrays.stream(response.players.sample)
            .map(p -> stripColorCodes(p.name))
            .collect(Collectors.toList());
    }

    private String moddedLabel(MCPingResponse response) {
        if (response.forgeData != null) {
            return response.forgeData.mods != null && response.forgeData.mods.length > 0
                ? "Forge (" + response.forgeData.mods.length + " mods)"
                : "Forge";
        }
        if (response.modinfo != null) {
            return "Forge";
        }
        return null;
    }
}
