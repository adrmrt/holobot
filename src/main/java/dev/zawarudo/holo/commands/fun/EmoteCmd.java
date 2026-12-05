package dev.zawarudo.holo.commands.fun;

import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.modules.emotes.EmoteManager;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import net.dv8tion.jda.api.entities.Icon;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Webhook;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.CustomEmoji;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@CommandInfo(name = "emote",
    description = "Sends a specified emote in the channel as if you had nitro. It uses a fake profile (also called a webhook message) to show who sent the emote.\n\n You may also just use the emote name with the bot prefix.",
    usage = "<emote_name>",
    example = "kekw",
    category = CommandCategory.IMAGE)
public class EmoteCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(EmoteCmd.class);

    private final EmoteManager emoteManager;

    public EmoteCmd(EmoteManager emoteManager) {
        this.emoteManager = emoteManager;
    }

    @Override
    public void execute(@NotNull CommandContext ctx) {
        if (ctx.argCount() == 1) {
            sendEmote(ctx);
        } else if (ctx.argCount() == 2 && ctx.args().getFirst().equals("search")) {
            searchEmote(ctx);
        } else if (ctx.argCount() == 3 && ctx.args().getFirst().equals("rename")) {
            renameEmote(ctx);
        }
    }

    private void sendEmote(CommandContext ctx) {
        if (ctx.member().isEmpty()) return;

        String emoteName = ctx.args().getFirst();

        try {
            Optional<CustomEmoji> emojiOptional = emoteManager.getEmoteByName(emoteName);

            if (emojiOptional.isEmpty()) {
                ctx.reply().errorEmbed(String.format("I couldn't find an emote called `%s`.", emoteName));
                return;
            }

            sendEmoteMessage(ctx, emojiOptional.get());
        } catch (SQLException e) {
            LOGGER.error("Could not look up the emote {}.", emoteName, e);
            ctx.reply().errorEmbed("Something went wrong while looking up this emote. Please try again later.");
        }
    }

    private void searchEmote(CommandContext ctx) {
        if (!ctx.isBotOwner()) return;

        String keyword = ctx.args().get(1);

        try {
            List<CustomEmoji> emotes = emoteManager.searchEmotesByName(keyword);

            if (emotes.isEmpty()) {
                ctx.reply().errorEmbed(String.format("No emotes found for `%s`.", keyword));
                return;
            }

            // TODO: Find better way to display emote search results
            String resultsMessage = emotes.stream().map(CustomEmoji::getName).collect(Collectors.joining("\n"));
            List<String> chunks = splitMessage(resultsMessage);

            // Only the results delete themselves, so the other messages keep the invoke to reply to
            ctx.invocation().deleteInvokeIfPossible();
            for (String chunk : chunks) {
                ctx.reply().text(chunk).thenAccept(msg -> msg.delete()
                    .queueAfter(ResponseLifetime.LONG.duration(), ResponseLifetime.LONG.unit()));
            }
        } catch (SQLException e) {
            LOGGER.error("Could not search emotes for {}.", keyword, e);
            ctx.reply().errorEmbed("Something went wrong while searching emotes. Please try again later.");
        }
    }

    private void renameEmote(CommandContext ctx) {
        if (!ctx.isBotOwner()) return;

        String emote = ctx.args().get(1);
        String newName = ctx.args().get(2);

        try {
            emoteManager.renameEmote(emote, newName);
            ctx.reply().text(String.format("The emote `%s` has been successfully renamed to `%s`", emote, newName));
        } catch (SQLException e) {
            LOGGER.error("Could not rename the emote {} to {}.", emote, newName, e);
            ctx.reply().errorEmbed("Something went wrong while renaming the emote. Please try again later.");
        }
    }

    private Webhook getWebhook(TextChannel channel, @NotNull Member member) throws IOException {
        String avatarUrl = member.getEffectiveAvatarUrl();
        Icon icon = getIcon(avatarUrl);
        return channel.createWebhook(createWebhookId()).setName(member.getEffectiveName()).setAvatar(icon).complete();
    }

    private String createWebhookId() {
        String selfId = Bootstrap.holo.getJDA().getSelfUser().getId();
        return String.format("weebhook-holo-%s", selfId);
    }

    private Icon getIcon(String urlString) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) URI.create(urlString).toURL().openConnection();
        connection.setRequestMethod("GET");
        connection.connect();
        return Icon.from(connection.getInputStream());
    }

    /**
     * Sends an emote as webhook message.
     */
    public void sendEmoteMessage(CommandContext ctx, CustomEmoji emote) {
        if (ctx.member().isEmpty()) {
            return;
        }

        // Webhooks only exist in text channels, not in threads or voice channels
        if (!(ctx.channel() instanceof TextChannel channel)) {
            ctx.reply().errorEmbed("I can only send emotes in text channels.");
            return;
        }

        ctx.invocation().deleteInvokeIfPossible();

        try {
            Webhook webhook = getWebhook(channel, ctx.member().orElseThrow());
            webhook.sendMessage(emote.getImageUrl()).queue(m -> webhook.delete().queue());
        } catch (IOException e) {
            reportSendFailure(ctx, e);
        }
    }

    private static void reportSendFailure(CommandContext ctx, IOException e) {
        LOGGER.error("Could not send an emote as {}.", ctx.user().getName(), e);
        ctx.reply().errorEmbed("Something went wrong while sending the emote. Please try again later.");
    }

    @Deprecated(forRemoval = true)
    private List<String> splitMessage(String message) {
        List<String> chunks = new ArrayList<>();
        int start = 0;

        while (start < message.length()) {
            int end = Math.min(start + Message.MAX_CONTENT_LENGTH, message.length());

            if (end < message.length() && message.charAt(end) != '\n') {
                int lastNewline = message.lastIndexOf('\n', end);
                if (lastNewline > start) {
                    end = lastNewline + 1;
                }
            }
            chunks.add(message.substring(start, end));
            start = end;
        }
        return chunks;
    }
}
