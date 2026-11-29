package dev.zawarudo.holo.commands.image;

import com.google.common.primitives.Ints;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.modules.aoc.data.AdventOfCodeClient;
import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.modules.aoc.graph.AdventOfCodeGraph;
import dev.zawarudo.holo.modules.aoc.graph.ChartType;
import dev.zawarudo.holo.utils.DateTimeUtils;
import dev.zawarudo.holo.utils.ImageOperations;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import dev.zawarudo.holo.utils.exceptions.APIException;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.utils.FileUpload;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;

@CommandInfo(name = "aoc",
    description = "Displays the graph of Advent of Code",
    category = CommandCategory.IMAGE)
public class AoCStatsCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(AoCStatsCmd.class);

    private static final int LEADERBOARD_ID = 1501119;
    private static final int FIRST_YEAR = 2015;

    @Override
    public void execute(@NotNull CommandContext ctx) {
        ctx.invocation().deleteInvokeIfPossible();

        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Europe/Zurich"));
        // Without a year, show the latest event: this year's from December on, last year's before
        int year = now.getMonthValue() == 12 ? now.getYear() : now.getYear() - 1;

        if (ctx.hasArgs()) {
            Integer parsed = Ints.tryParse(ctx.args().getFirst());
            if (parsed == null || parsed < FIRST_YEAR || parsed > now.getYear()) {
                ctx.reply().errorEmbed(String.format("Please provide a year between %d and %d.", FIRST_YEAR, now.getYear()));
                return;
            }
            year = parsed;
        }

        ctx.reply().typing();

        String token = Bootstrap.holo.getConfig().getAocToken();

        Leaderboard leaderboard;
        try {
            leaderboard = AdventOfCodeClient.getLeaderboard(year, LEADERBOARD_ID, token);
        } catch (APIException ex) {
            ctx.reply().errorEmbed("Something went wrong while fetching the AOC data. Please try again later.");
            LOGGER.error("Failed to fetch the AoC leaderboard for {}.", year, ex);
            return;
        }

        BufferedImage image = AdventOfCodeGraph.createGraph(ChartType.STACKED_BAR_CHART, leaderboard).generateImage();

        String name = String.format("aoc_%s.png", DateTimeUtils.getCurrentDateTimeString());

        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle(String.format("Advent of Code %d Stats", year));
        builder.setImage("attachment://" + name);
        ctx.member().ifPresent(m -> builder.setFooter("Invoked by " + m.getEffectiveName(), ctx.user().getEffectiveAvatarUrl()));

        try (InputStream input = ImageOperations.toInputStream(image)) {
            FileUpload upload = FileUpload.fromData(input, name);
            ctx.channel().sendFiles(upload).setEmbeds(builder.build()).queue();
        } catch (IOException ex) {
            ctx.reply().errorEmbed("An error occurred while sending the image. Please try again later.");
            LOGGER.error("An error occurred while sending the AoC image.", ex);
        }
    }
}
