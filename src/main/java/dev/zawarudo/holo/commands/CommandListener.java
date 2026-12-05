package dev.zawarudo.holo.commands;

import dev.zawarudo.holo.commands.fun.EmoteCmd;
import dev.zawarudo.holo.commands.image.ActionCmd;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.PermissionManager;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.CommandContextFactory;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.utils.Formatter;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.emoji.CustomEmoji;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.internal.utils.PermissionUtil;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static dev.zawarudo.holo.utils.LoggingUtils.withMdc;

/**
 * Class that listens to messages and checks if a bot command has been called. If that's
 * the case, it executes the command with the given arguments.
 */
public class CommandListener extends ListenerAdapter {

    private final CommandManager cmdManager;
    private final PermissionManager permManager;

    private final ExecutorService executorService;

    private final CommandContextFactory ctxFactory;

    private static final Logger LOGGER = LoggerFactory.getLogger(CommandListener.class);
    private static final Logger AUDIT = LoggerFactory.getLogger("audit");

    static final String UNEXPECTED_ERROR = "Something went wrong while running this command. Please try again later.";

    public CommandListener(CommandManager cmdManager, PermissionManager permManager, ExecutorService executor, CommandContextFactory ctxFactory) {
        this.cmdManager = cmdManager;
        this.permManager = permManager;
        this.executorService = executor;
        this.ctxFactory = ctxFactory;
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        // Ignore webhooks and bots
        if (event.isWebhookMessage() || event.getAuthor().isBot()) {
            return;
        }

        final String prefix = getPrefix(event);
        final String rawMsg = event.getMessage().getContentRaw();

        // Ignore messages without the bot prefix
        if (!rawMsg.startsWith(prefix) || rawMsg.equals(prefix)) {
            return;
        }

        String withoutPrefix = rawMsg.replaceFirst("(?i)" + Pattern.quote(prefix), "");
        List<String> split = parseArguments(withoutPrefix);
        if (split.isEmpty()) {
            return;
        }

        String invoke = split.getFirst().toLowerCase(Locale.ROOT);

        // Build MDC context for logging
        Map<String, String> mdc = new HashMap<>();
        mdc.put("guildId", event.isFromGuild() ? event.getGuild().getId() : "DM");
        mdc.put("channelId", event.getChannel().getId());
        mdc.put("userId", event.getAuthor().getId());
        mdc.put("command", cmdManager.isValidName(invoke) ? cmdManager.getCommand(invoke).getName() : invoke);

        List<String> args = (split.size() > 1) ? split.subList(1, split.size()) : List.of();

        // Action shortcut, such as <hug
        ActionCmd actionCmd = (ActionCmd) cmdManager.getCommand("action");
        if (actionCmd.isAction(invoke)) {
            CommandContext ctx = ctxFactory.createForMessage(event, actionCmd.getName(), invoke, args, prefix);
            run(ctx, actionCmd, mdc, "Action command invoked",
                c -> actionCmd.displayAction(c, actionCmd.getAction(invoke), c.args()));
            return;
        }

        // No valid command
        if (!cmdManager.isValidName(invoke)) {
            checkEmoteInvoke(event, invoke, prefix, mdc);
            return;
        }

        CommandMetadata cmd = cmdManager.getCommand(invoke);
        CommandContext ctx = ctxFactory.createForMessage(event, cmd.getName(), invoke, args, prefix);
        run(ctx, cmd, mdc, "Command invoked", ((ExecutableCommand) cmd)::execute);
    }

    /**
     * Checks that the command's module is enabled and that the invoker may use the command, then runs it on the executor.
     * Every entry point goes through here: commands and the action and emote shortcuts.
     */
    private void run(
        CommandContext ctx,
        CommandMetadata cmd,
        Map<String, String> mdc,
        String logMessage,
        Consumer<CommandContext> command
    ) {
        // Log before the checks, so a refused invocation shows up too, such as one from a blacklisted user
        log(mdc, logMessage);

        // Modules can only be disabled per server, so a DM has no config and passes
        Optional<CommandModule.ModuleId> moduleId = cmdManager.getModuleOf(cmd);
        boolean moduleDisabled = moduleId.isPresent()
            && ctx.guildConfig().map(cfg -> !cfg.isModuleEnabled(moduleId.get())).orElse(false);
        if (moduleDisabled) {
            log(mdc, "Command refused: module " + moduleId.get().id() + " is disabled");
            ctx.reply().errorEmbed("This command module is disabled on this server: `" + moduleId.get().id() + "`");
            return;
        }

        var decision = permManager.check(ctx, cmd);
        if (!decision.allowed()) {
            log(mdc, "Command refused: " + decision.reason());
            permManager.respondDenied(ctx, decision);
            return;
        }

        executorService.submit(withMdc(mdc, () -> runReportingErrors(ctx, command)));
    }

    private static void log(Map<String, String> mdc, String message) {
        MDC.setContextMap(mdc);
        try {
            AUDIT.info(message);
            LOGGER.info(message);
        } finally {
            MDC.clear();
        }
    }

    /**
     * Runs the command and answers the invoker if it fails, so a failing command never leaves them without a response.
     */
    static void runReportingErrors(CommandContext ctx, Consumer<CommandContext> command) {
        try {
            command.accept(ctx);
        } catch (InsufficientPermissionException ex) {
            reportMissingPermission(ctx, ex);
        } catch (Exception ex) {
            LOGGER.error("An error occurred while executing a command.", ex);
            ctx.reply().errorEmbed(UNEXPECTED_ERROR);
        }
    }

    @Override
    public void onSlashCommandInteraction(@NotNull SlashCommandInteractionEvent event) {
        // TODO: Slash command invocations
    }

    private String getPrefix(MessageReceivedEvent e) {
        if (e.isFromGuild()) {
            return Bootstrap.holo.getGuildConfigManager()
                .getOrCreate(e.getGuild())
                .getPrefix();
        }

        return Bootstrap.holo.getConfig().getDefaultPrefix();
    }

    // TODO: Extract into a dedicated Tokenizer class if parsing rules grow
    /**
     * Parses the given input string into a list of arguments, recognizing spaces as delimiters. Arguments
     * enclosed in double quotes are treated as single arguments.
     */
    static List<String> parseArguments(String input) {
        List<String> arguments = new ArrayList<>();
        Pattern pattern = Pattern.compile("[^\\s\"']+|\"([^\"]*)\"");
        Matcher matcher = pattern.matcher(input);

        while (matcher.find()) {
            if (matcher.group(1) != null) {
                arguments.add(matcher.group(1));
            } else {
                arguments.add(matcher.group());
            }
        }
        return arguments;
    }

    /**
     * Tells the invoker which permission the bot lacks: in the channel if the bot can reply there, otherwise by DM.
     */
    private static void reportMissingPermission(CommandContext ctx, InsufficientPermissionException ex) {
        String permissionName = ex.getPermission().getName();
        Guild guild = ctx.guild().orElseThrow();

        // The report is an embed that replies to the invoking message
        boolean canReply = PermissionUtil.checkPermission(
            ctx.channel().asGuildMessageChannel().getPermissionContainer(),
            guild.getSelfMember(),
            Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_HISTORY
        );

        if (canReply) {
            ctx.reply().errorEmbed("I'm missing the `" + permissionName + "` permission to run this command. "
                + "Please update my permissions.");
            return;
        }

        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle("Missing Permission");
        builder.setDescription("Cannot perform action due to a lack of permission. Please update my permissions " +
            "so I can run the called command.");
        builder.addField("Permission", Formatter.asCodeBlock(permissionName), false);

        String channelLink = String.format("https://discord.com/channels/%s/%s", guild.getId(), ctx.channel().getId());
        builder.addField("Channel", channelLink, false);
        ctx.message().ifPresent(msg -> builder.addField("Message", channelLink + "/" + msg.getId(), false));

        User user = ctx.user();
        user.openPrivateChannel().queue(dm -> dm.sendMessageEmbeds(builder.build()).queue(s -> {
            },
            err -> LOGGER.warn("Can't send a private message because I have been blocked by {} (ID: {}).",
                user.getName(), user.getId())));
    }

    private void checkEmoteInvoke(MessageReceivedEvent event, String invoke, String prefix, Map<String, String> mdc) {
        // Only guild channels support webhooks
        if (!event.isFromGuild()) {
            return;
        }

        // Check MANAGE_WEBHOOKS permission
        if (!PermissionUtil.checkPermission(
            event.getGuildChannel().getPermissionContainer(),
            event.getGuild().getSelfMember(),
            Permission.MANAGE_WEBHOOKS)) {
            return;
        }

        EmoteCmd cmd = (EmoteCmd) cmdManager.getCommand("emote");
        CommandContext ctx = ctxFactory.createForMessage(event, cmd.getName(), invoke, List.of(), prefix);

        Optional<CustomEmoji> emote;
        try {
            emote = Bootstrap.holo.getEmoteManager().getEmoteByName(invoke);
        } catch (SQLException ex) {
            LOGGER.error("Could not look up the emote {}.", invoke, ex);
            ctx.reply().errorEmbed("Something went wrong while looking up this emote. Please try again later.");
            return;
        }

        emote.ifPresent(e -> run(ctx, cmd, mdc, "Emote invoked", c -> cmd.sendEmoteMessage(c, e)));
    }
}
