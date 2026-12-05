package dev.zawarudo.holo.commands.general;

import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import net.dv8tion.jda.api.EmbedBuilder;
import org.jetbrains.annotations.NotNull;


@CommandInfo(name = "ping",
    description = "Shows the ping of the bot",
    alias = {"pong"},
    category = CommandCategory.GENERAL)
public class PingCmd implements CommandMetadata, ExecutableCommand {

    @Override
    public void execute(@NotNull CommandContext ctx) {
        ctx.invocation().deleteInvokeIfPossible();
        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle("Pong!");
        builder.setDescription("Ping: `...` ms\nHeartbeat: `...` ms");
        long start = System.currentTimeMillis();
        ctx.reply().embed(builder.build(), ResponseLifetime.STATUS).thenAccept(message -> {
            long ms = System.currentTimeMillis() - start;
            // Edit the sent embed, which carries the footer the reply may have added
            EmbedBuilder result = new EmbedBuilder(message.getEmbeds().getFirst())
                .setDescription("Ping: `" + ms + "` ms\nHeartbeat: `" + message.getJDA().getGatewayPing() + "` ms");
            message.editMessageEmbeds(result.build()).queue();
        });
    }
}
