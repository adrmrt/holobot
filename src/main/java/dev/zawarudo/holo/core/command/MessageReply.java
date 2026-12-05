package dev.zawarudo.holo.core.command;

import dev.zawarudo.holo.core.misc.EmbedColor;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Replies to the invoking message, or sends to its channel once the bot has deleted that message.
 * A response shows who invoked the command exactly once:
 * a reply points to the invoking message, and any other response names the invoker,
 * an embed in its footer and text in a last line.
 */
public final class MessageReply implements CommandContext.Reply {

    private final @NotNull CommandContext.Invocation invocation;
    /** The message to answer instead of the invoking one, or {@code null} to answer the invoking one. */
    private final @Nullable Message target;

    public MessageReply(@NotNull CommandContext.Invocation invocation) {
        this(invocation, null);
    }

    private MessageReply(@NotNull CommandContext.Invocation invocation, @Nullable Message target) {
        this.invocation = invocation;
        this.target = target;
    }

    @Override
    public CommandContext.Reply to(@NotNull Message target) {
        return new MessageReply(invocation, target);
    }

    @Override
    public void typing() {
        invocation.channel().sendTyping().queue();
    }

    @Override
    public CompletableFuture<Message> text(@NotNull String content) {
        Message to = replyTarget();
        String text = pointsToInvoke() ? content : withInvokerNote(content);
        return queue(to != null ? to.reply(text) : invocation.channel().sendMessage(text));
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull EmbedBuilder embed, @NotNull FileUpload... files) {
        return queue(send(List.of(embed.build())).addFiles(files));
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull MessageEmbed embed, @NotNull ResponseLifetime lifetime) {
        return embeds(List.of(embed), lifetime);
    }

    @Override
    public CompletableFuture<Message> embeds(@NotNull List<MessageEmbed> embeds, @NotNull ResponseLifetime lifetime) {
        CompletableFuture<Message> sent = queue(send(embeds));
        sent.thenAccept(msg -> deleteAfter(msg, lifetime));
        return sent;
    }

    @Override
    public void file(@NotNull FileUpload file) {
        Message to = replyTarget();
        (to != null ? to.replyFiles(file) : invocation.channel().sendFiles(file)).queue();
    }

    @Override
    public void errorEmbed(@NotNull String content) {
        // An error is for the invoker, not for the message they replied to
        if (target != null) {
            new MessageReply(invocation).errorEmbed(content);
            return;
        }

        MessageEmbed embed = new EmbedBuilder()
            .setTitle("Error")
            .setDescription(content)
            .setColor(EmbedColor.ERROR.getColor())
            .build();

        // In a DM the error stays: the bot can't delete the invoking message there, and nobody else sees the channel
        if (!invocation.inGuild()) {
            queue(send(List.of(embed)));
            return;
        }
        embed(embed, ResponseLifetime.ACKNOWLEDGEMENT);

        // The invoking message goes with the error, unless the bot already deleted it or may not delete it
        Message invoke = replyTarget();
        if (invoke != null && invocation.canDeleteInvoke()) {
            deleteAfter(invoke, ResponseLifetime.ACKNOWLEDGEMENT);
        }
    }

    private static void deleteAfter(@NotNull Message message, @NotNull ResponseLifetime lifetime) {
        message.delete().queueAfter(lifetime.duration(), lifetime.unit(), null, _ -> {
            // Ignore if someone already deleted the message
        });
    }

    private @NotNull MessageCreateAction send(@NotNull List<MessageEmbed> embeds) {
        Message to = replyTarget();
        if (!pointsToInvoke()) {
            embeds = embeds.stream().map(this::withInvokerFooter).toList();
        }
        return to != null ? to.replyEmbeds(embeds) : invocation.channel().sendMessageEmbeds(embeds);
    }

    private @NotNull MessageEmbed withInvokerFooter(@NotNull MessageEmbed embed) {
        // Keep a footer the command set itself, such as a page count.
        if (embed.getFooter() != null) {
            return embed;
        }
        EmbedBuilder builder = new EmbedBuilder(embed);
        CommandContext.addInvokerFooter(builder, invocation);
        return builder.build();
    }

    /** Ends the text with a small line that names the invoker, if it still fits in one message. */
    private @NotNull String withInvokerNote(@NotNull String content) {
        Member member = invocation.member();
        if (member == null) {
            return content;
        }
        String note = "\n-# Invoked by " + MarkdownSanitizer.escape(member.getEffectiveName());
        return content.length() + note.length() <= Message.MAX_CONTENT_LENGTH ? content + note : content;
    }

    /** Returns {@code true} if a response replies to the invoking message, so it needn't name the invoker. */
    private boolean pointsToInvoke() {
        return target == null && replyTarget() != null;
    }

    /** Returns the message a response replies to, or {@code null} to send to the channel. */
    private @Nullable Message replyTarget() {
        if (target != null) {
            return target;
        }
        return invocation.invokeDeleted() ? null : invocation.message();
    }

    /** Queues the action, keeping JDA's default failure logging, and returns the message once sent. */
    private static CompletableFuture<Message> queue(@NotNull RestAction<Message> action) {
        CompletableFuture<Message> sent = new CompletableFuture<>();
        action.queue(sent::complete);
        return sent;
    }
}
