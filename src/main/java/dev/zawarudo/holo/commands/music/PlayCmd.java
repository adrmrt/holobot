package dev.zawarudo.holo.commands.music;

import com.sedmelluq.discord.lavaplayer.player.AudioLoadResultHandler;
import com.sedmelluq.discord.lavaplayer.tools.FriendlyException;
import com.sedmelluq.discord.lavaplayer.track.AudioPlaylist;
import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.modules.music.GuildMusicManager;
import dev.zawarudo.holo.modules.music.PlayerManager;
import dev.zawarudo.holo.utils.ParsingUtils;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.unions.AudioChannelUnion;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Objects;

@CommandInfo(name = "play",
    description = "Play a track or playlist from YouTube, SoundCloud, Bandcamp, Vimeo, Twitch, or a direct HTTP URL. Adds to the queue if something is already playing.",
    usage = "<url>",
    alias = {"p"},
    category = CommandCategory.MUSIC)
public class PlayCmd extends AbstractMusicCommand implements ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlayCmd.class);

    @Override
    public void execute(@NotNull CommandContext ctx) {
        ctx.invocation().deleteInvokeIfPossible();

        Guild guild = ctx.guild().orElseThrow();
        Member member = ctx.member().orElseThrow();

        EmbedBuilder builder = new EmbedBuilder();
        builder.setColor(getEmbedColor());

        if (!isUserInAudioChannel(member)) {
            ctx.reply().errorEmbed("You need to be in a voice channel to use this command!");
            return;
        }

        if (isBotInAudioChannel(guild) && !isUserInSameAudioChannel(member, guild)) {
            ctx.reply().errorEmbed("I'm already playing in " + Objects.requireNonNull(getConnectedChannel(guild)).getAsMention() + "!");
            return;
        }

        if (!ctx.hasArgs()) {
            ctx.reply().errorEmbed("Please provide a link!");
            return;
        }

        String link = ctx.args().getFirst().replace("<", "").replace(">", "");

        if (!ParsingUtils.isValidUrl(link)) {
            ctx.reply().errorEmbed("Please provide a valid link!");
            return;
        }

        // Join VC after explicitly validating link
        if (!isBotInAudioChannel(guild)) {
            AudioChannelUnion userChannel = getMemberVoiceState(member).getChannel();
            guild.getAudioManager().openAudioConnection(userChannel);
        }

        GuildMusicManager musicManager = PlayerManager.getInstance().getMusicManager(guild);
        AudioLoadResultHandler audioLoadResultHandler = getAudioLoadResultHandler(ctx.reply(), builder, link, musicManager);
        PlayerManager.getInstance().loadAndPlay(guild, link, audioLoadResultHandler);
    }

    /**
     * Creates an {@link AudioLoadResultHandler} object that handles the result of the audio loading and returns it.
     */
    private AudioLoadResultHandler getAudioLoadResultHandler(CommandContext.Reply reply, EmbedBuilder builder, String link, GuildMusicManager musicManager) {
        return new AudioLoadResultHandler() {
            @Override
            public void trackLoaded(AudioTrack track) {
                musicManager.scheduler.enqueue(track);

                builder.setTitle("Added to the queue");
                String artworkUrl = getThumbnailUrl(track);
                if (artworkUrl != null) builder.setThumbnail(artworkUrl);
                builder.addField("Title", track.getInfo().title, false);
                builder.addField("Uploader", track.getInfo().author, false);
                builder.addField("Link", "[Open](" + link + ")", false);
                reply.embed(builder.build(), ResponseLifetime.STATUS);
            }

            @Override
            public void playlistLoaded(AudioPlaylist playlist) {
                List<AudioTrack> tracks = playlist.getTracks();
                musicManager.scheduler.enqueue(tracks);

                builder.setTitle("Added to the queue");
                builder.setDescription("`" + tracks.size() + "` tracks from playlist `" + playlist.getName() + "`");
                builder.addField("Link", "[Open](" + link + ")", false);
                reply.embed(builder.build(), ResponseLifetime.STATUS);
            }

            @Override
            public void noMatches() {
                reply.errorEmbed("I couldn't find any matches for the given link! Please make sure it's a valid link and try again.");
            }

            @Override
            public void loadFailed(FriendlyException exception) {
                reply.errorEmbed("Something went wrong while loading the track! Please try again later.");

                if (LOGGER.isErrorEnabled()) {
                    LOGGER.error("Load failed for track: {}", link, exception);
                }
            }
        };
    }
}
