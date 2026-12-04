package dev.zawarudo.holo.commands;

import dev.zawarudo.holo.core.command.CommandContext;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.FileUpload;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Capturing Reply for use in command unit tests. Records the last call made to
 * each reply method so tests can assert on it.
 * Returned futures never complete, as if Discord never answered.
 */
public class CapturingReply implements CommandContext.Reply {

    public String lastText;
    public String lastError;
    public MessageEmbed lastEmbed;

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
        return new CompletableFuture<>();
    }

    @Override
    public CompletableFuture<Message> embed(@NotNull MessageEmbed embed, int duration, TimeUnit unit) {
        lastEmbed = embed;
        return new CompletableFuture<>();
    }

    @Override
    public void file(@NotNull FileUpload file) {
    }

    @Override
    public void embedAndDeleteInvoke(@NotNull MessageEmbed embed, int duration, TimeUnit unit) {
    }

    @Override
    public void errorEmbed(@NotNull String content, boolean delete) {
        lastError = content;
    }
}
