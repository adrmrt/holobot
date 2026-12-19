package dev.zawarudo.holo.modules.pokemon;

import dev.zawarudo.holo.commands.CommandModule;
import dev.zawarudo.holo.core.GuildConfigManager;
import dev.zawarudo.holo.core.misc.EmbedColor;
import dev.zawarudo.holo.database.dao.PokemonDao;
import dev.zawarudo.holo.database.dao.PokemonDao.SpawnRow;
import dev.zawarudo.holo.modules.pokemon.model.Pokemon;
import dev.zawarudo.holo.modules.pokemon.model.PokemonSpecies;
import dev.zawarudo.holo.utils.ImageOperations;
import dev.zawarudo.holo.utils.exceptions.APIException;
import dev.zawarudo.holo.utils.exceptions.InvalidIdException;
import dev.zawarudo.holo.utils.exceptions.NotFoundException;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Manages the wild {@link Pokemon} in each spawn channel: spawning, guessing, catching, fleeing,
 * and restoring them after a restart. A periodic sweep spawns into empty channels and lets
 * uncaught Pokemon flee.
 */
public class PokemonSpawnManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(PokemonSpawnManager.class);

    public static final String CATCH_BUTTON_ID = "pokemon:catch";
    public static final int MAX_WRONG_GUESSES = 3;

    private static final Duration FLEE_AFTER = Duration.ofHours(6);
    private static final Duration REVEAL_VISIBLE_FOR = Duration.ofMinutes(2);
    private static final long SWEEP_INTERVAL_SECONDS = 60;
    /** A legendary or mythical Pokemon is kept 1 in this many times, otherwise it is re-rolled. */
    static final int LEGENDARY_KEEP_ONE_IN = 10;
    static final int SHINY_ONE_IN = 512;
    private static final Color SHINY_COLOR = new Color(255, 215, 0);

    /** A wild Pokemon waiting in a channel, with the number of wrong guesses per user. */
    public record WildPokemon(long channelId, long guildId, long messageId, Pokemon pokemon, PokemonSpecies species,
                              boolean shiny, long spawnedAt, Map<Long, Integer> wrongGuesses) {

        WildPokemon(long channelId, long guildId, long messageId, Pokemon pokemon, PokemonSpecies species, boolean shiny, long spawnedAt) {
            this(channelId, guildId, messageId, pokemon, species, shiny, spawnedAt, new ConcurrentHashMap<>());
        }

        public String name() {
            return species.getName("en");
        }

        public int points() {
            return PokemonUtils.catchPoints(species.isLegendary() || species.isMythical(), shiny);
        }
    }

    /** Outcome of a guess. */
    public sealed interface GuessResult {
        /** The Pokemon was caught or fled before the guess arrived. */
        record Gone() implements GuessResult {
        }

        record NoGuessesLeft() implements GuessResult {
        }

        record Wrong(int guessesLeft) implements GuessResult {
        }

        /** The guess was "Nidoran" without its gender. It doesn't count as wrong. */
        record GenderMissing() implements GuessResult {
        }

        record Caught(WildPokemon pokemon) implements GuessResult {
        }
    }

    private final PokemonDao dao;
    private final GuildConfigManager guildConfigManager;
    private final JDA jda;
    private final ScheduledExecutorService scheduler;
    private final ExecutorService io;

    /** Spawn channel ids mapped to their guild ids. */
    private final Map<Long, Long> channels = new ConcurrentHashMap<>();
    /** Spawn channel ids mapped to the wild Pokemon waiting there. */
    private final Map<Long, WildPokemon> wild = new ConcurrentHashMap<>();
    /** Spawn channel ids mapped to a Pokemon saved before the restart that isn't in {@link #wild} yet. */
    private final Map<Long, SpawnRow> unrestored = new ConcurrentHashMap<>();
    /** Channels with a spawn or restore in progress, so the sweep and a catch can't spawn twice. */
    private final Set<Long> busy = ConcurrentHashMap.newKeySet();

    public PokemonSpawnManager(PokemonDao dao, GuildConfigManager guildConfigManager, JDA jda,
                               ScheduledExecutorService scheduler, ExecutorService io) {
        this.dao = dao;
        this.guildConfigManager = guildConfigManager;
        this.jda = jda;
        this.scheduler = scheduler;
        this.io = io;
    }

    /**
     * Loads the spawn channels, restores their waiting Pokemon in the background, and starts the periodic sweep.
     * Call once at startup.
     */
    public void start() {
        loadChannels();
        io.execute(() -> unrestored.keySet().forEach(this::restore));
        scheduler.scheduleWithFixedDelay(this::safeSweep, SWEEP_INTERVAL_SECONDS, SWEEP_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Registers the channel for spawns and spawns its first Pokemon.
     *
     * @return {@code false} if the channel was already a spawn channel.
     */
    public boolean addChannel(@NotNull StandardGuildMessageChannel channel) throws SQLException {
        long channelId = channel.getIdLong();
        dao.insertSpawn(channelId, channel.getGuild().getIdLong());
        if (channels.putIfAbsent(channelId, channel.getGuild().getIdLong()) != null) {
            return false;
        }
        spawn(channelId, null, false);
        return true;
    }

    /**
     * Stops spawns in the channel and deletes its waiting Pokemon.
     *
     * @return {@code false} if the channel wasn't a spawn channel.
     */
    public boolean removeChannel(long channelId) throws SQLException {
        if (!channels.containsKey(channelId)) {
            return false;
        }
        // First, so that a failed delete can be tried again
        dao.deleteSpawn(channelId);
        channels.remove(channelId);
        SpawnRow saved = unrestored.remove(channelId);
        if (saved != null) {
            deleteMessage(channelId, saved.messageId());
        }
        WildPokemon old = wild.remove(channelId);
        if (old != null) {
            deleteMessage(channelId, old.messageId());
        }
        return true;
    }

    public boolean isSpawnChannel(long channelId) {
        return channels.containsKey(channelId);
    }

    public List<Long> getChannels(long guildId) {
        return channels.entrySet().stream()
            .filter(e -> e.getValue() == guildId)
            .map(Map.Entry::getKey)
            .sorted()
            .toList();
    }

    public boolean isEnabled(@NotNull Guild guild) {
        return guildConfigManager.getOrCreate(guild).isModuleEnabled(CommandModule.ModuleId.POKEMON);
    }

    /** Whether the bot may post spawn messages, an embed with an image, in the channel and find them after a restart. */
    public static boolean canSpawnIn(@NotNull StandardGuildMessageChannel channel) {
        return channel.getGuild().getSelfMember().hasPermission(channel, Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY,
            Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_ATTACH_FILES);
    }

    /**
     * Replaces the waiting Pokemon in a spawn channel with the given one, or a random one if {@code null}.
     *
     * @return {@code false} if that failed. The waiting Pokemon then stays.
     */
    public boolean forceSpawn(long channelId, @Nullable Pokemon pokemon) {
        return spawn(channelId, pokemon, true);
    }

    /** Frees the channel for the next sweep if the deleted message was its spawn message. */
    public void onMessageDeleted(long channelId, long messageId) {
        wild.computeIfPresent(channelId, (_, pokemon) -> pokemon.messageId() == messageId ? null : pokemon);
    }

    /** Whether the Pokemon of this spawn message was saved before a restart and can't be caught again yet. */
    public boolean isRestoring(long channelId, long messageId) {
        SpawnRow saved = unrestored.get(channelId);
        return saved != null && saved.messageId() == messageId;
    }

    public Optional<WildPokemon> getWild(long channelId) {
        return Optional.ofNullable(wild.get(channelId));
    }

    public int guessesLeft(@NotNull WildPokemon pokemon, long userId) {
        return MAX_WRONG_GUESSES - pokemon.wrongGuesses().getOrDefault(userId, 0);
    }

    /**
     * Checks a guess for the Pokemon shown in the given spawn message. Only the first correct guess catches it.
     */
    public GuessResult guess(long channelId, long messageId, long userId, @NotNull String guess) {
        WildPokemon current = wild.get(channelId);
        if (current == null || current.messageId() != messageId) {
            return new GuessResult.Gone();
        }
        if (guessesLeft(current, userId) <= 0) {
            return new GuessResult.NoGuessesLeft();
        }

        Set<String> names = PokemonUtils.nameKeys(current.species().getName("en"), current.species().getName("de"));
        if (!names.contains(PokemonUtils.normalizeName(guess))) {
            if (PokemonUtils.lacksGender(guess, current.name())) {
                return new GuessResult.GenderMissing();
            }
            int wrong = current.wrongGuesses().merge(userId, 1, Integer::sum);
            return new GuessResult.Wrong(MAX_WRONG_GUESSES - wrong);
        }
        if (!wild.remove(channelId, current)) {
            return new GuessResult.Gone();
        }
        return new GuessResult.Caught(current);
    }

    /**
     * Saves the catch, reveals the Pokemon in its spawn message, and spawns the next one. Blocks on
     * the database and PokeAPI, so call it off the event thread.
     *
     * @return {@code false} if the catch couldn't be saved. The Pokemon can then be caught again.
     */
    public boolean completeCatch(@NotNull WildPokemon caught, @NotNull User catcher, @NotNull String catcherName) {
        int points = caught.points();
        try {
            dao.insertCatch(catcher.getIdLong(), caught.guildId(), caught.species().getPokedexId(), caught.name(),
                caught.shiny(), points, System.currentTimeMillis());
        } catch (SQLException e) {
            LOGGER.error("Failed to save the catch of {} by user id={}", caught.name(), catcher.getIdLong(), e);
            giveBack(caught);
            return false;
        }
        clearSavedSpawn(caught);
        String total = "";
        try {
            total = String.format(" (server total: %d)", dao.findPoints(caught.guildId(), catcher.getIdLong()));
        } catch (SQLException e) {
            LOGGER.error("Failed to load the points of user id={}", catcher.getIdLong(), e);
        }

        EmbedBuilder builder = revealEmbed(caught, caught.shiny() ? "✨ Shiny %s caught! ✨" : "The wild %s has been caught!");
        StringBuilder description = new StringBuilder();
        if (caught.species().isLegendary()) {
            description.append("This was a legendary Pokémon!\n");
        } else if (caught.species().isMythical()) {
            description.append("This was a mythical Pokémon!\n");
        }
        if (caught.shiny()) {
            description.append("This was a shiny Pokémon!");
        }
        builder.setDescription(description.toString().strip());
        builder.setFooter(String.format("Caught by %s • +%d %s%s", catcherName, points,
            points == 1 ? "point" : "points", total), catcher.getEffectiveAvatarUrl());
        reveal(caught, builder);
        spawn(caught.channelId(), null, false);
        return true;
    }

    private void giveBack(WildPokemon pokemon) {
        if (wild.putIfAbsent(pokemon.channelId(), pokemon) != null) {
            // Another one has spawned in the meantime
            deleteMessage(pokemon.channelId(), pokemon.messageId());
        } else {
            dropIfChannelRemoved(pokemon);
        }
    }

    private void flee(WildPokemon fled) {
        StandardGuildMessageChannel channel = findChannel(fled.channelId());
        // Without permissions the Pokemon stays, because its message can't be edited
        if (channel == null || !canSpawnIn(channel)) {
            return;
        }
        // Caught or replaced in the meantime
        if (!wild.remove(fled.channelId(), fled)) {
            return;
        }
        clearSavedSpawn(fled);
        reveal(fled, revealEmbed(fled, fled.shiny() ? "✨ The shiny %s fled... ✨" : "The wild %s fled!"));
        spawn(fled.channelId(), null, false);
    }

    private void clearSavedSpawn(WildPokemon pokemon) {
        try {
            dao.clearSpawn(pokemon.channelId(), pokemon.messageId());
        } catch (SQLException e) {
            LOGGER.error("Failed to clear the spawn in channel id={}", pokemon.channelId(), e);
        }
    }

    /**
     * Spawns a Pokemon in the channel: the given one, or a random one if {@code null}. Skipped if the
     * channel is no longer a spawn channel, or if a Pokemon is already waiting there and {@code replace}
     * is {@code false}. A replaced Pokemon stays until the new one is there.
     *
     * @return whether the Pokemon spawned
     */
    private boolean spawn(long channelId, @Nullable Pokemon forced, boolean replace) {
        if (!busy.add(channelId)) {
            return false;
        }
        try {
            boolean occupied = wild.containsKey(channelId) || unrestored.containsKey(channelId);
            if (!channels.containsKey(channelId) || (occupied && !replace)) {
                return false;
            }
            StandardGuildMessageChannel channel = findChannel(channelId);
            if (channel == null) {
                LOGGER.warn("Pokémon spawn channel id={} is not accessible; skipping spawn.", channelId);
                return false;
            }
            if (!canSpawnIn(channel)) {
                LOGGER.warn("Missing permissions to spawn a Pokémon in channel id={}; skipping spawn.", channelId);
                return false;
            }

            PokemonSpecies species = forced != null ? speciesOf(forced) : randomSpecies();
            Pokemon pokemon = forced != null ? forced : pokemonOf(species);
            boolean shiny = rollShiny();

            BufferedImage image = drawSilhouette(pokemon);
            EmbedBuilder builder = new EmbedBuilder()
                .setTitle("A wild Pokémon appeared!")
                .setDescription("Press **Catch** and type its name!")
                .setImage("attachment://pokemon.png")
                .setColor(EmbedColor.POKEMON.getColor());

            Message msg = channel.sendFiles(FileUpload.fromData(ImageOperations.toInputStream(image), "pokemon.png"))
                .setEmbeds(builder.build())
                .addComponents(ActionRow.of(Button.primary(CATCH_BUTTON_ID, "Catch")))
                .complete();

            long now = System.currentTimeMillis();
            WildPokemon spawned = new WildPokemon(channelId, channel.getGuild().getIdLong(), msg.getIdLong(), pokemon, species, shiny, now);
            // Saved before it can be caught, so a catch always clears the saved spawn after this
            try {
                dao.updateSpawn(channelId, pokemon.getPokedexId(), shiny, msg.getIdLong(), now);
            } catch (SQLException e) {
                LOGGER.error("Failed to save the spawn in channel id={}; it will be lost on a restart.", channelId, e);
            }
            SpawnRow saved = unrestored.remove(channelId);
            if (saved != null) {
                deleteMessage(channelId, saved.messageId());
            }
            WildPokemon old = wild.put(channelId, spawned);
            if (old != null) {
                deleteMessage(channelId, old.messageId());
            }
            return !dropIfChannelRemoved(spawned);
        } catch (Exception e) {
            LOGGER.error("Failed to spawn a Pokémon in channel id={}", channelId, e);
            return false;
        } finally {
            busy.remove(channelId);
        }
    }

    /** Removes the Pokemon again if its channel was removed before the Pokemon was in {@link #wild}. */
    private boolean dropIfChannelRemoved(WildPokemon pokemon) {
        if (channels.containsKey(pokemon.channelId())) {
            return false;
        }
        if (wild.remove(pokemon.channelId(), pokemon)) {
            deleteMessage(pokemon.channelId(), pokemon.messageId());
        }
        return true;
    }

    /** Returns the text or announcement channel, since a spawn channel can be changed from one to the other. */
    private @Nullable StandardGuildMessageChannel findChannel(long channelId) {
        return jda.getChannelById(StandardGuildMessageChannel.class, channelId);
    }

    private PokemonSpecies randomSpecies() throws APIException {
        PokemonSpecies species = fetchRandomSpecies();
        while ((species.isLegendary() || species.isMythical())
            && ThreadLocalRandom.current().nextInt(LEGENDARY_KEEP_ONE_IN) != 0) {
            species = fetchRandomSpecies();
        }
        return species;
    }

    // PokeAPI lookups, the sprite download and the shiny roll; package-private so tests can replace them

    PokemonSpecies fetchRandomSpecies() throws APIException {
        return PokeApiClient.getRandomPokemonSpecies();
    }

    Pokemon fetchPokemon(int id) throws APIException, InvalidIdException {
        return PokeApiClient.getPokemon(id);
    }

    PokemonSpecies speciesOf(Pokemon pokemon) throws APIException, NotFoundException {
        return pokemon.getPokemonSpecies();
    }

    Pokemon pokemonOf(PokemonSpecies species) throws APIException, NotFoundException {
        return species.getPokemon();
    }

    BufferedImage drawSilhouette(Pokemon pokemon) throws IOException {
        return PokemonUtils.drawHiddenPokemon(pokemon);
    }

    boolean rollShiny() {
        return ThreadLocalRandom.current().nextInt(SHINY_ONE_IN) == 0;
    }

    private EmbedBuilder revealEmbed(WildPokemon pokemon, String titleFormat) {
        Pokemon.Sprites.Artwork artwork = pokemon.pokemon().getSprites().getOther().getArtwork();
        String image = pokemon.shiny() && artwork.getFrontShiny() != null ? artwork.getFrontShiny() : artwork.getFrontDefault();
        return new EmbedBuilder()
            .setTitle(String.format(titleFormat, pokemon.name()))
            .setImage(image)
            .setColor(pokemon.shiny() ? SHINY_COLOR : EmbedColor.POKEMON.getColor());
    }

    /** Replaces the silhouette and Catch button with the reveal, then deletes the message after a while. */
    private void reveal(WildPokemon pokemon, EmbedBuilder builder) {
        StandardGuildMessageChannel channel = findChannel(pokemon.channelId());
        if (channel == null) {
            return;
        }
        if (!canSpawnIn(channel)) {
            // The bot lost a permission it needs to edit the message, but it may always delete its own
            deleteMessage(pokemon.channelId(), pokemon.messageId());
            return;
        }
        channel.editMessageById(pokemon.messageId(), new MessageEditBuilder()
                .setEmbeds(builder.build())
                .setComponents(List.of())
                .setAttachments(List.of())
                .build())
            .queue(
                msg -> msg.delete().queueAfter(REVEAL_VISIBLE_FOR.toSeconds(), TimeUnit.SECONDS, null, _ -> {
                }),
                err -> LOGGER.warn("Failed to reveal the Pokémon in channel id={}", pokemon.channelId(), err)
            );
    }

    private void deleteMessage(long channelId, long messageId) {
        StandardGuildMessageChannel channel = findChannel(channelId);
        if (channel != null && channel.getGuild().getSelfMember().hasPermission(channel, Permission.VIEW_CHANNEL)) {
            channel.deleteMessageById(messageId).queue(null, _ -> {
            });
        }
    }

    private void loadChannels() {
        try {
            for (SpawnRow row : dao.findAllSpawns()) {
                if (row.hasPokemon()) {
                    unrestored.put(row.channelId(), row);
                }
                channels.put(row.channelId(), row.guildId());
            }
        } catch (SQLException e) {
            LOGGER.error("Failed to load the Pokémon spawn channels", e);
        }
    }

    /** Makes the Pokemon saved for the channel catchable again. If that fails, the next sweep tries again. */
    private void restore(long channelId) {
        if (!busy.add(channelId)) {
            return;
        }
        try {
            SpawnRow row = unrestored.get(channelId);
            StandardGuildMessageChannel channel = findChannel(channelId);
            if (row == null || channel == null) {
                return;
            }
            if (!messageExists(channel, row.messageId())) {
                // Deleted while the bot was offline; the sweep spawns a new one
                unrestored.remove(channelId, row);
                return;
            }
            Pokemon pokemon = fetchPokemon(row.pokemonId());
            WildPokemon restored = new WildPokemon(channelId, row.guildId(), row.messageId(), pokemon,
                speciesOf(pokemon), row.shiny(), row.spawnedAt());
            wild.put(channelId, restored);
            if (!unrestored.remove(channelId, row)) {
                // The channel was removed in the meantime, and its spawn message with it
                wild.remove(channelId, restored);
            }
        } catch (Exception e) {
            LOGGER.error("Failed to restore the Pokémon in channel id={}; trying again in the next sweep.", channelId, e);
        } finally {
            busy.remove(channelId);
        }
    }

    private static boolean messageExists(StandardGuildMessageChannel channel, long messageId) {
        try {
            channel.retrieveMessageById(messageId).complete();
            return true;
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MESSAGE) {
                return false;
            }
            throw e;
        }
    }

    private void safeSweep() {
        try {
            sweep();
        } catch (Exception e) {
            LOGGER.error("Pokémon spawn sweep failed", e);
        }
    }

    private void sweep() {
        long now = System.currentTimeMillis();
        channels.forEach((channelId, guildId) -> {
            Guild guild = jda.getGuildById(guildId);
            if (guild == null || !isEnabled(guild)) {
                return;
            }
            if (findChannel(channelId) == null) {
                // The guild is loaded but the channel isn't, so the channel was deleted
                io.execute(() -> removeDeleted(channelId));
                return;
            }
            if (unrestored.containsKey(channelId)) {
                io.execute(() -> restore(channelId));
                return;
            }
            WildPokemon current = wild.get(channelId);
            if (current == null) {
                io.execute(() -> spawn(channelId, null, false));
            } else if (now - current.spawnedAt() >= FLEE_AFTER.toMillis()) {
                io.execute(() -> flee(current));
            }
        });
    }

    private void removeDeleted(long channelId) {
        try {
            removeChannel(channelId);
            LOGGER.info("Removed Pokémon spawn channel id={} because it was deleted.", channelId);
        } catch (SQLException e) {
            LOGGER.error("Failed to remove the deleted Pokémon spawn channel id={}", channelId, e);
        }
    }
}
