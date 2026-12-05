package dev.zawarudo.holo.commands;

import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.FileUpload;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Capturing Reply for use in command unit tests. Records the last call made to
 * each reply method so tests can assert on it.
 * Returned futures never complete, as if Discord never answered.
 */
public class CapturingReply implements CommandContext.Reply {

    public String lastText;
    public String lastError;
    public MessageEmbed lastEmbed;
    /** The lifetime of the last embed, or {@code null} if it lasts. */
    public ResponseLifetime lastLifetime;

    @Override
    public void typing() {
    }

    @Override
    public CompletableFuture<Message> text(@NotNull String content) {
        lastText = content;
        return new CompletableFuture<>();
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull EmbedBuilder embed, @NotNull FileUpload... files) {
        lastEmbed = embed.build();
        lastLifetime = null;
        return new CompletableFuture<>();
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull MessageEmbed embed, @NotNull ResponseLifetime lifetime) {
        lastEmbed = embed;
        lastLifetime = lifetime;
        return new CompletableFuture<>();
    }

    @Override
    public CompletableFuture<Message> embeds(@NotNull List<MessageEmbed> embeds, @NotNull ResponseLifetime lifetime) {
        lastEmbed = embeds.getLast();
        lastLifetime = lifetime;
        return new CompletableFuture<>();
    }

    @Override
    public void file(@NotNull FileUpload file) {
    }

    @Override
    public void errorEmbed(@NotNull String content) {
        lastError = content;
    }

    /** Records responses to the target like any other response. */
    @Override
    public CommandContext.Reply to(@NotNull Message target) {
        return this;
    }
}
