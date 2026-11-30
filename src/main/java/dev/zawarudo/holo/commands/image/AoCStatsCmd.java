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
import net.dv8tion.jda.api.utils.TimeFormat;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@CommandInfo(name = "aoc",
    description = """
        Shows the Advent of Code stats of the private leaderboard as one of these charts:
        - `stars` (default): for each day, how many people have two stars, one star or no star, stacked in one bar. Also `stacked`.
        - `bars`: the same counts as side-by-side bars. Also `grouped`.
        - `effort`: the median minutes from the first to the second star of each day. Also `part2` or `p2`.
        - `pace`: when people got the first star of each day: on the unlock day, within a week, later in December or after December. Also `when` or `timing`.
        - `timeline`: all stars collected over time, from December 1 to after December. Also `history`.

        Without a year, the chart shows the latest event: this year's from December 1 on, last year's before. \
        Add a year from 2015 on to see an older event. The chart type and the year can be in any order.""",
    usage = "[stars|bars|effort|pace|timeline] [year]",
    example = "effort 2024",
    category = CommandCategory.IMAGE)
public class AoCStatsCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(AoCStatsCmd.class);

    private static final int LEADERBOARD_ID = 1501119;
    private static final int FIRST_YEAR = 2015;

    /**
     * Keywords and aliases of the charts.
     */
    private static final Map<String, ChartType> CHARTS = Map.ofEntries(
        Map.entry("stars", ChartType.STACKED_BAR_CHART),
        Map.entry("stacked", ChartType.STACKED_BAR_CHART),
        Map.entry("bars", ChartType.BAR_CHART),
        Map.entry("grouped", ChartType.BAR_CHART),
        Map.entry("effort", ChartType.PART2_EFFORT),
        Map.entry("part2", ChartType.PART2_EFFORT),
        Map.entry("p2", ChartType.PART2_EFFORT),
        Map.entry("pace", ChartType.SOLVE_TIMING),
        Map.entry("when", ChartType.SOLVE_TIMING),
        Map.entry("timing", ChartType.SOLVE_TIMING),
        Map.entry("timeline", ChartType.STARS_OVER_TIME),
        Map.entry("history", ChartType.STARS_OVER_TIME)
    );

    record Request(int year, ChartType chart) {
    }

    @NotNull
    @Override
    public String getDescription() {
        // A December unlock, so Discord shows the viewer's winter time all year
        Instant unlock = Leaderboard.unlockTime(Year.now(Leaderboard.AOC_ZONE).getValue(), 1);
        return CommandMetadata.super.getDescription()
            + "\n\nNew puzzles unlock every day at " + TimeFormat.TIME_SHORT.format(unlock) + " (your time).";
    }

    @Override
    public void execute(@NotNull CommandContext ctx) {
        boolean invokeDeleted = ctx.invocation().deleteInvokeIfPossible();

        Request request;
        try {
            request = parse(ctx.args(), ZonedDateTime.now(ZoneId.of("Europe/Zurich")));
        } catch (IllegalArgumentException ex) {
            ctx.reply().errorEmbed(ex.getMessage());
            return;
        }
        int year = request.year();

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

        BufferedImage image = AdventOfCodeGraph.createGraph(request.chart(), leaderboard).generateImage();

        String name = String.format("aoc_%s.png", DateTimeUtils.getCurrentDateTimeString());

        EmbedBuilder builder = new EmbedBuilder();
        builder.setTitle(String.format("Advent of Code %d Stats", year));
        builder.setImage("attachment://" + name);
        ctx.addInvokerFooter(builder, invokeDeleted);

        try (InputStream input = ImageOperations.toInputStream(image)) {
            FileUpload upload = FileUpload.fromData(input, name);
            ctx.channel().sendFiles(upload).setEmbeds(builder.build()).queue();
        } catch (IOException ex) {
            ctx.reply().errorEmbed("An error occurred while sending the image. Please try again later.");
            LOGGER.error("An error occurred while sending the AoC image.", ex);
        }
    }

    /**
     * Reads an optional year and an optional chart keyword, in any order.
     *
     * @throws IllegalArgumentException With a message for the user if an argument is invalid or repeated.
     */
    static Request parse(List<String> args, ZonedDateTime now) {
        Integer year = null;
        ChartType chart = null;

        for (String arg : args) {
            Integer parsedYear = Ints.tryParse(arg);
            ChartType parsedChart = CHARTS.get(arg.toLowerCase(Locale.ROOT));
            if (parsedYear != null) {
                if (year != null) {
                    throw new IllegalArgumentException("Please provide only one year.");
                }
                if (parsedYear < FIRST_YEAR || parsedYear > now.getYear()) {
                    throw new IllegalArgumentException(String.format("Please provide a year between %d and %d.", FIRST_YEAR, now.getYear()));
                }
                year = parsedYear;
            } else if (parsedChart != null) {
                if (chart != null) {
                    throw new IllegalArgumentException("Please provide only one chart type.");
                }
                chart = parsedChart;
            } else {
                throw new IllegalArgumentException(String.format("Unknown chart `%s`. Use `stars`, `bars`, `effort`, `pace` or `timeline`.", arg));
            }
        }

        if (year == null) {
            // Show the latest event: this year's from December on, last year's before
            year = now.getMonthValue() == 12 ? now.getYear() : now.getYear() - 1;
        }
        return new Request(year, Objects.requireNonNullElse(chart, ChartType.STACKED_BAR_CHART));
    }
}
