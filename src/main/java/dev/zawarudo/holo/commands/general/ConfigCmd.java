package dev.zawarudo.holo.commands.general;

import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.commands.CommandModule;
import dev.zawarudo.holo.commands.ModuleRegistry;
import dev.zawarudo.holo.core.GuildConfig;
import dev.zawarudo.holo.core.GuildConfigManager;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.utils.Formatter;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Command to change the configurations of the bot for the guild.
 */
@CommandInfo(name = "config",
    description = "See and change the configuration of the bot for this guild.",
    adminOnly = true,
    category = CommandCategory.GENERAL)
public class ConfigCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConfigCmd.class);

    private final GuildConfigManager configManager;
    private final ModuleRegistry moduleRegistry;

    public ConfigCmd(GuildConfigManager configManager, ModuleRegistry moduleRegistry) {
        this.configManager = configManager;
        this.moduleRegistry = moduleRegistry;
    }

    @Override
    public void execute(@NotNull CommandContext ctx) {
        ctx.invocation().deleteInvokeIfPossible();

        GuildConfig cfg = configManager.getOrCreate(ctx.guild().orElseThrow());

        if (!ctx.hasArgs()) {
            showCurrentConfig(ctx, cfg);
            return;
        }

        String config = ctx.args().getFirst().toLowerCase(Locale.ROOT);

        switch (config) {
            case "prefix" -> {
                if (ctx.argCount() == 1) showPrefixInfo(ctx, cfg);
                else changePrefix(ctx, cfg);
            }
            case "nsfw" -> {
                if (ctx.argCount() == 1) showNSFWInfo(ctx, cfg);
                else changeNSFW(ctx, cfg);
            }
            case "modules" -> showModules(ctx, cfg);
            case "module" -> handleModule(ctx, cfg);
            case "reset" -> resetConfiguration(ctx);
            default -> showUnknownConfigurationEmbed(ctx, cfg);
        }
    }

    private void showCurrentConfig(CommandContext ctx, GuildConfig cfg) {
        String prefix = cfg.getPrefix();
        Guild guild = ctx.guild().orElseThrow();

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(String.format("Bot Configuration for %s", guild.getName()))
            .setThumbnail(guild.getIconUrl())
            .setDescription(
                "Here you can see all my configurations for this server.\n" +
                    "To see a specific configuration and how to change it, run:\n" +
                    Formatter.asCodeBlock(prefix + "config <config_name>")
            )
            .addField("Prefix", Formatter.asCodeBlock(prefix), true)
            .addField("NSFW", Formatter.asCodeBlock(cfg.isNSFWEnabled() ? "Enabled" : "Disabled"), true)
            .addField("Modules", Formatter.asCodeBlock(prefix + "config modules"), false);

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void showPrefixInfo(CommandContext ctx, GuildConfig cfg) {
        String prefix = cfg.getPrefix();
        Guild guild = ctx.guild().orElseThrow();

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(String.format("Bot Prefix for %s", guild.getName()))
            .setDescription(
                "The prefix is needed to run commands.\n" +
                    "To change my prefix, run:\n" +
                    Formatter.asCodeBlock(prefix + "config prefix <new_prefix>")
            )
            .addField("Current Prefix", Formatter.asCodeBlock(prefix), false);

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void changePrefix(CommandContext ctx, GuildConfig cfg) {
        String newPrefix = ctx.args().get(1);
        cfg.setPrefix(newPrefix);

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Prefix Changed")
            .addField("New Prefix", Formatter.asCodeBlock(newPrefix), false);

        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);
        saveChanges(ctx, cfg);
    }

    private void showNSFWInfo(CommandContext ctx, GuildConfig cfg) {
        String prefix = cfg.getPrefix();
        Guild guild = ctx.guild().orElseThrow();

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(String.format("NSFW Configuration for %s", guild.getName()))
            .setDescription(
                "This configuration determines if commands that might be considered NSFW are allowed.\n" +
                    "If enabled, NSFW commands can only be used in channels marked as 18+.\n" +
                    "If disabled, no NSFW commands can be used in this server.\n\n" +
                    "To change it, run:\n" +
                    Formatter.asCodeBlock(prefix + "config nsfw <true/false>")
            )
            .addField("Status", Formatter.asCodeBlock(cfg.isNSFWEnabled() ? "Enabled" : "Disabled"), false);

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void changeNSFW(CommandContext ctx, GuildConfig cfg) {
        boolean nsfw = Boolean.parseBoolean(ctx.args().get(1));
        cfg.setAllowNSFW(nsfw);

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("NSFW Config Changed")
            .setDescription("NSFW commands are now **" + (nsfw ? "enabled" : "disabled") + "**.");

        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);
        saveChanges(ctx, cfg);
    }

    private void showModules(CommandContext ctx, GuildConfig cfg) {
        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Command Modules")
            .setDescription(
                "List of command modules and their status.\n" +
                    "For details about a module or to change its status, use:\n" +
                    Formatter.asCodeBlock(cfg.getPrefix() + "config module <moduleId> [enable|disable]")
            );

        boolean any = false;

        for (CommandModule module : moduleRegistry.all()) {
            any = true;
            boolean enabled = cfg.isModuleEnabled(module.id());
            builder.addField(module.id().id(), Formatter.asCodeBlock(enabled ? "Enabled" : "Disabled"), false);
        }

        if (!any) {
            builder.addField("No modules", "No modules registered.", false);
        }

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void handleModule(CommandContext ctx, GuildConfig cfg) {
        String prefix = cfg.getPrefix();

        if (ctx.argCount() < 2) {
            ctx.reply().errorEmbed("Please provide a module id. Usage:\n"
                + Formatter.asCodeBlock(prefix + "config module <moduleId> [enable|disable]"));
            return;
        }

        String rawId = ctx.args().get(1).toLowerCase(Locale.ROOT);

        CommandModule.ModuleId moduleId = CommandModule.ModuleId.fromId(rawId).orElse(null);
        if (moduleId == null) {
            ctx.reply().errorEmbed("I don't know a module with the id `" + rawId + "`. See all modules with:\n"
                + Formatter.asCodeBlock(prefix + "config modules"));
            return;
        }

        CommandModule module = moduleRegistry.find(moduleId).orElse(null);
        if (module == null) {
            ctx.reply().errorEmbed("Module `" + moduleId.id() + "` is known but not registered.");
            return;
        }

        if (ctx.argCount() == 2) {
            showModule(ctx, cfg, module);
        } else {
            changeModule(ctx, cfg, module);
        }
    }

    private void showModule(CommandContext ctx, GuildConfig cfg, CommandModule module) {
        boolean enabled = cfg.isModuleEnabled(module.id());

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Module: " + module.id().id())
            .setDescription(module.description())
            .addField("Status", Formatter.asCodeBlock(enabled ? "Enabled" : "Disabled"), false)
            .addField(
                "Hint",
                "Change status via:\n" + Formatter.asCodeBlock(cfg.getPrefix() + "config module " + module.id().id() + " <enable|disable>"),
                false
            );

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    private void changeModule(CommandContext ctx, GuildConfig cfg, CommandModule module) {
        String action = ctx.args().get(2).toLowerCase(Locale.ROOT);
        if (!action.equals("enable") && !action.equals("disable")) {
            ctx.reply().errorEmbed("Please use `enable` or `disable`. Usage:\n"
                + Formatter.asCodeBlock(cfg.getPrefix() + "config module " + module.id().id() + " <enable|disable>"));
            return;
        }

        boolean enable = action.equals("enable");
        cfg.setModuleEnabled(module.id(), enable);

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Module Config Changed")
            .setDescription("The `" + module.id().id() + "` module is now **" + (enable ? "enabled" : "disabled") + "**.");

        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);
        saveChanges(ctx, cfg);
    }

    private void resetConfiguration(CommandContext ctx) {
        GuildConfig newCfg = configManager.resetConfigurationForGuild(ctx.guild().orElseThrow());

        String prefix = newCfg.getPrefix();

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle("Reset Bot Configuration")
            .setDescription("My configuration for this server has been reset to the default settings.")
            .addField("Prefix", Formatter.asCodeBlock(prefix), false);

        ctx.reply().embed(builder.build(), ResponseLifetime.ACKNOWLEDGEMENT);

        saveChanges(ctx, newCfg);
    }

    private void showUnknownConfigurationEmbed(CommandContext ctx, GuildConfig cfg) {
        ctx.reply().errorEmbed(String.format("I don't know a configuration with the name `%s`. To see a " +
            "list of configurations, use the following command:```%sconfig```", ctx.args().getFirst(), cfg.getPrefix()));
    }

    /**
     * Saves the new configuration in the database.
     */
    private void saveChanges(CommandContext ctx, GuildConfig config) {
        try {
            configManager.persist(config);
        } catch (SQLException ex) {
            ctx.reply().errorEmbed("Something went wrong while updating your configuration in the " +
                "database. We will try to fix this ASAP.");
            LOGGER.error("Something went wrong while storing the updated config in the database.", ex);
        }
    }
}
