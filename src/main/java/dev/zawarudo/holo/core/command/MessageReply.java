package dev.zawarudo.holo.core.command;

import dev.zawarudo.holo.core.misc.EmbedColor;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Replies to the invoking message, or sends to its channel once the bot has deleted that message.
 * An embed shows who invoked the command exactly once:
 * a reply points to the invoking message, and an embed sent to the channel names the invoker in its footer.
 */
public final class MessageReply implements CommandContext.Reply {

    private static final int ERROR_DELETE_AFTER_SECONDS = 30;

    private final @NotNull CommandContext.Invocation invocation;

    public MessageReply(@NotNull CommandContext.Invocation invocation) {
        this.invocation = invocation;
    }

    @Override
    public void typing() {
        invocation.channel().sendTyping().queue();
    }

    @Override
    public CompletableFuture<Message> text(@NotNull String content) {
        Message invoke = replyTarget();
        return queue(invoke != null ? invoke.reply(content) : invocation.channel().sendMessage(content));
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull EmbedBuilder embed, @NotNull FileUpload... files) {
        return queue(send(embed.build()).addFiles(files));
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull MessageEmbed embed, int duration, TimeUnit unit) {
        CompletableFuture<Message> sent = queue(send(embed));
        sent.thenAccept(msg -> msg.delete().queueAfter(duration, unit, null, _ -> {
            // Ignore if someone already deleted the message
        }));
        return sent;
    }

    @Override
    public void file(@NotNull FileUpload file) {
        Message invoke = replyTarget();
        (invoke != null ? invoke.replyFiles(file) : invocation.channel().sendFiles(file)).queue();
    }

    @Override
    public void embedAndDeleteInvoke(@NotNull MessageEmbed embed, int duration, TimeUnit unit) {
        embed(embed, duration, unit);
        Message invoke = invocation.message();
        if (invoke != null) {
            invoke.delete().queueAfter(duration, unit, null, _ -> {
            });
        }
    }

    @Override
    public void errorEmbed(@NotNull String content, boolean delete) {
        MessageEmbed embed = new EmbedBuilder()
            .setTitle("Error")
            .setDescription(content)
            .setColor(EmbedColor.ERROR.getColor())
            .build();
        if (delete) {
            embed(embed, ERROR_DELETE_AFTER_SECONDS, TimeUnit.SECONDS);
        } else {
            send(embed).queue();
        }
    }

    private @NotNull MessageCreateAction send(@NotNull MessageEmbed embed) {
        Message invoke = replyTarget();
        if (invoke != null) {
            return invoke.replyEmbeds(embed);
        }
        // Keep a footer the command set itself, such as a page count.
        if (embed.getFooter() == null) {
            EmbedBuilder builder = new EmbedBuilder(embed);
            CommandContext.addInvokerFooter(builder, invocation);
            embed = builder.build();
        }
        return invocation.channel().sendMessageEmbeds(embed);
    }

    /** Returns the invoking message while a reply can point to it, or {@code null} once the bot has deleted it. */
    private @Nullable Message replyTarget() {
        return invocation.invokeDeleted() ? null : invocation.message();
    }

    /** Queues the action, keeping JDA's default failure logging, and returns the message once sent. */
    private static CompletableFuture<Message> queue(@NotNull RestAction<Message> action) {
        CompletableFuture<Message> sent = new CompletableFuture<>();
        action.queue(sent::complete);
        return sent;
    }
}
