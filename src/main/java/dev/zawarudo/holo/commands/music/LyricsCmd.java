package dev.zawarudo.holo.commands.music;

import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.modules.music.LrclibClient;
import dev.zawarudo.holo.modules.music.LrclibClient.Lyrics;
import dev.zawarudo.holo.utils.Formatter;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import dev.zawarudo.holo.utils.exceptions.APIException;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.utils.TimeFormat;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

@CommandInfo(name = "lyrics",
    description = "Shows the lyrics of a song. Add the artist for the best match.",
    usage = "<song title and artist>",
    example = "never gonna give you up rick astley",
    category = CommandCategory.MUSIC)
public class LyricsCmd extends AbstractMusicCommand implements ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(LyricsCmd.class);

    private static final String CUT_SUFFIX = "\n[...]";

    @Override
    public void execute(@NotNull CommandContext ctx) {
        if (!ctx.hasArgs()) {
            ctx.reply().errorEmbed("Please provide a song name to search for.");
            return;
        }

        ctx.reply().typing();

        Optional<Lyrics> result;
        try {
            result = LrclibClient.search(ctx.argString());
        } catch (LrclibClient.RateLimitedException ex) {
            ctx.reply().errorEmbed("Too many lyrics requests right now. Please try again " + TimeFormat.RELATIVE.format(ex.getRetryAt()) + ".");
            LOGGER.warn("LRCLIB is rate limiting the bot until {}.", ex.getRetryAt());
            return;
        } catch (APIException ex) {
            ctx.reply().errorEmbed("Something went wrong while fetching the lyrics. Please try again in a few minutes!");
            LOGGER.error("Failed to fetch the lyrics for {}.", ctx.argString(), ex);
            return;
        }

        if (result.isEmpty()) {
            ctx.reply().errorEmbed("Couldn't find any lyrics for `" + ctx.argString() + "`.");
            return;
        }
        Lyrics lyrics = result.get();

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(Formatter.truncate(lyrics.track() + " by " + lyrics.artist(), MessageEmbed.TITLE_MAX_LENGTH))
            .setDescription(fitDescription(lyrics.text()))
            .setColor(getEmbedColor());
        ctx.reply().embed(builder);
    }

    /**
     * Cuts the lyrics at the last line break that fits into an embed description.
     */
    static String fitDescription(String text) {
        if (text.length() <= MessageEmbed.DESCRIPTION_MAX_LENGTH) {
            return text;
        }
        String cut = text.substring(0, MessageEmbed.DESCRIPTION_MAX_LENGTH - CUT_SUFFIX.length());
        int lastLineBreak = cut.lastIndexOf('\n');
        return (lastLineBreak > 0 ? cut.substring(0, lastLineBreak) : cut) + CUT_SUFFIX;
    }
}
