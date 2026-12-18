package dev.zawarudo.holo.commands.games;

import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.modules.palworld.Pal;
import dev.zawarudo.holo.modules.palworld.PalSphereClient;
import dev.zawarudo.holo.modules.palworld.Paldeck;
import dev.zawarudo.holo.modules.palworld.PalworldWikiClient;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import dev.zawarudo.holo.utils.exceptions.APIException;
import net.dv8tion.jda.api.EmbedBuilder;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;
import java.util.stream.Collectors;

@CommandInfo(name = "palpedia",
    description = "Looks up a Pal and returns its Paldeck information.",
    usage = "<Pal name or Paldeck number>",
    alias = {"paldeck"},
    guildOnly = false,
    category = CommandCategory.GAMES)
public class PalpediaCmd implements CommandMetadata, ExecutableCommand {

    private static final Logger LOGGER = LoggerFactory.getLogger(PalpediaCmd.class);

    @Override
    public void execute(@NotNull CommandContext ctx) {
        if (!ctx.hasArgs()) {
            ctx.reply().errorEmbed("Please provide a name or a Paldeck number!");
            return;
        }
        ctx.reply().typing();

        Paldeck paldeck;
        try {
            paldeck = PalSphereClient.getPaldeck();
        } catch (APIException e) {
            LOGGER.error("Could not load the Paldeck", e);
            ctx.reply().errorEmbed("Something went wrong. Please try again in a few minutes!");
            return;
        }

        Optional<Pal> result = paldeck.find(String.join(" ", ctx.args()));
        if (result.isEmpty()) {
            ctx.reply().errorEmbed("Pal not found. Please check for typos or that you used the right Paldeck number!");
            return;
        }
        Pal pal = result.get();

        Optional<String> entry;
        try {
            entry = PalworldWikiClient.getPaldeckEntry(pal.displayName());
        } catch (APIException e) {
            LOGGER.error("Could not load the Paldeck entry of {}", pal.displayName(), e);
            ctx.reply().errorEmbed("Something went wrong. Please try again in a few minutes!");
            return;
        }

        String elements = pal.elements().isEmpty() ? "None" : pal.elements().stream()
            .map(element -> element.getEmoji() + " " + element.getDisplayName())
            .collect(Collectors.joining("\n"));
        String work = pal.workSuitability().isEmpty() ? "None" : pal.workSuitability().stream()
            .map(w -> w.label() + " Lv " + w.level())
            .collect(Collectors.joining(", "));
        Pal.Stats stats = pal.stats();
        Pal.PartnerSkill partnerSkill = pal.partnerSkill();
        // The dataset puts the names of other partner skills between pipes, such as |Queen Bee Command|
        String skillText = String.join("\n", partnerSkill.descriptionSections()).replace("|", "");

        EmbedBuilder builder = new EmbedBuilder()
            .setTitle(pal.displayName() + " | #" + pal.paldeckNumber(), pal.pageUrl())
            .setThumbnail(pal.imageUrl())
            .addField("Element", elements, true)
            .addField("Size", pal.size(), true)
            .addField("Stats", "HP " + stats.hp() + "\nAttack " + stats.shotAttack() + "\nDefense " + stats.defense(), true)
            .addField("Work Suitability", work, false);
        if (!pal.elements().isEmpty()) {
            builder.setColor(pal.elements().getFirst().getColor());
        }
        entry.ifPresent(text -> builder.addField("Paldeck Entry", text, false));
        builder.addField("Partner Skill: " + partnerSkill.title(), skillText, false);
        ctx.reply().embed(builder);
    }
}
