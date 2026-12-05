package dev.zawarudo.holo.commands.general;

import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import org.jetbrains.annotations.NotNull;

import java.util.List;

@CommandInfo(name = "serverroles",
    description = "Shows all the roles of the server",
    category = CommandCategory.GENERAL)
public class ServerRolesCmd implements CommandMetadata, ExecutableCommand {

    /** Room kept free for the "... and N more" note. */
    private static final int OMITTED_NOTE_ROOM = 50;

    @Override
    public void execute(@NotNull CommandContext ctx) {
        ctx.invocation().deleteInvokeIfPossible();

        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle("Roles of " + ctx.guild().orElseThrow().getName());

        List<Role> roles = ctx.guild().orElseThrow().getRoles();

        if (roles.isEmpty()) {
            builder.setDescription("This server doesn't have any roles");
            ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
            return;
        }

        addRoles(builder, roles.stream()
            .map(role -> String.format("%s%n(%s)%n", role.getAsMention(), role.getId()))
            .toList());

        ctx.reply().embed(builder.build(), ResponseLifetime.LONG);
    }

    /**
     * Adds the roles as fields of up to {@link MessageEmbed#VALUE_MAX_LENGTH} characters.
     * Stops before the embed passes Discord's total length and names how many roles it left out.
     */
    static void addRoles(EmbedBuilder builder, List<String> roleTexts) {
        StringBuilder fieldContent = new StringBuilder();
        int counter = 0;
        int shown = 0;

        for (String roleText : roleTexts) {
            if (fieldContent.length() + roleText.length() > MessageEmbed.VALUE_MAX_LENGTH) {
                builder.addField(Integer.toString(counter), fieldContent.toString(), true);
                fieldContent = new StringBuilder();
                counter++;
            }
            if (builder.length() + fieldContent.length() + roleText.length() + OMITTED_NOTE_ROOM > MessageEmbed.EMBED_MAX_LENGTH_BOT) {
                break;
            }
            fieldContent.append(roleText);
            shown++;
        }

        if (!fieldContent.isEmpty()) {
            builder.addField(Integer.toString(counter), fieldContent.toString(), true);
        }
        if (shown < roleTexts.size()) {
            builder.setDescription("... and " + (roleTexts.size() - shown) + " more");
        }
    }
}
