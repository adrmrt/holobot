package dev.zawarudo.holo.core.command;

import com.sedmelluq.discord.lavaplayer.track.AudioTrack;
import com.sun.net.httpserver.HttpServer;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.BotConfig;
import dev.zawarudo.holo.core.Holo;
import dev.zawarudo.holo.database.Database;
import dev.zawarudo.holo.database.FlywayMigrator;
import dev.zawarudo.holo.modules.music.GuildMusicManager;
import dev.zawarudo.holo.modules.music.PlayerManager;
import io.github.cdimascio.dotenv.Dotenv;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.audio.hooks.ConnectionStatus;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.MessageReference;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.events.message.MessageDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.Route;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.utils.data.DataObject;
import net.dv8tion.jda.internal.requests.RestActionImpl;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLConnection;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Checks against live Discord that command responses reply, post to the channel and name the invoker as intended.
 *
 * <p>The test starts the bot from this checkout with {@code SMOKE_BOT_TOKEN} and an empty throwaway database,
 * in the guild {@code SMOKE_GUILD_ID}. It never reads {@code BOT_TOKEN}, so it can't start a session as the production bot.
 * The bot posts each command itself and the test runs it directly, because {@code CommandListener} ignores bot authors.
 * This leaves out prefix parsing and the permission checks in {@code CommandListener}.
 *
 * <p>The music checks play tones from a local web server in a temporary voice channel.
 * They show that the bot sends audio to Discord, not that a listener hears it.
 *
 * <p>The test deletes the temporary channels it creates.
 * See {@code docs/smoke-test.md} for the test bot's setup, its permissions and the run command.
 */
class DiscordSmokeIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final Recorder RECORDER = new Recorder();
    private static final Set<Long> SENT_BY_TEST = ConcurrentHashMap.newKeySet();
    private static final Pattern UPLOAD = Pattern.compile("https://(?:cdn|media)\\.discordapp\\.(?:com|net)/attachments/[^\"]+");

    private static Holo holo;
    private static Guild guild;
    private static String prefix;
    /** The bot may delete messages here. */
    private static TextChannel managed;
    /** The bot may not delete messages here, so responses reply to the invoke. */
    private static TextChannel unmanaged;
    /** The bot plays music here. Created by the first music check. */
    private static VoiceChannel voice;
    private static HttpServer toneServer;

    @BeforeAll
    static void start() throws Exception {
        Dotenv env = Dotenv.configure().ignoreIfMissing().load();
        String token = env.get("SMOKE_BOT_TOKEN");
        String guildId = env.get("SMOKE_GUILD_ID");
        assumeTrue(token != null && !token.isBlank(), "SMOKE_BOT_TOKEN not set - skipping Discord smoke tests");
        assumeTrue(guildId != null && !guildId.isBlank(), "SMOKE_GUILD_ID not set - skipping Discord smoke tests");
        prefix = env.get("DEFAULT_PREFIX", "<");

        String dbPath = Files.createTempDirectory("holo-smoke").resolve("smoke.db").toString();
        Database.setDbPath(dbPath);
        FlywayMigrator.migrate(dbPath);

        // The same API keys as production (the bot connects to GitHub at startup); only the bot, owner and database differ
        holo = new Holo(BotConfig.builder()
            .botToken(token)
            // Nobody is owner, so commands never message the real owner during a run
            .ownerId(0L)
            .defaultPrefix(prefix)
            .dbPath(dbPath)
            .deepAIKey(env.get("DEEP_AI_TOKEN", ""))
            .aocToken(env.get("AOC_TOKEN", ""))
            .saucenaoToken(env.get("SAUCE_NAO_TOKEN", ""))
            .githubToken(env.get("GITHUB_TOKEN", ""))
            .dictionaryKey(env.get("KEY_DICTIONARY", ""))
            .thesaurusKey(env.get("KEY_THESAURUS", ""))
            .catApiKey(env.get("CAT_API_KEY", ""))
            .malClientId(env.get("MAL_CLIENT_ID", ""))
            .build());
        Bootstrap.holo = holo;
        holo.registerEarlyManagers();

        JDA jda = holo.getJDA();
        jda.addEventListener(RECORDER);
        jda.awaitReady();
        awaitCommandsRegistered();

        guild = jda.getGuildById(guildId);
        assertNotNull(guild, "The test bot is not a member of SMOKE_GUILD_ID");
        assertFalse(guild.getSelfMember().hasPermission(Permission.ADMINISTRATOR),
            "The test bot must not be Administrator: it would ignore the channel override that denies Manage Messages");

        managed = guild.createTextChannel("smoke-managed").complete();
        unmanaged = guild.createTextChannel("smoke-unmanaged")
            .addMemberPermissionOverride(guild.getSelfMember().getIdLong(),
                EnumSet.noneOf(Permission.class), EnumSet.of(Permission.MESSAGE_MANAGE))
            .complete();
    }

    @AfterAll
    static void stop() {
        if (managed != null) managed.delete().complete();
        if (unmanaged != null) unmanaged.delete().complete();
        if (voice != null) {
            guild.getAudioManager().closeAudioConnection();
            voice.delete().complete();
        }
        if (toneServer != null) toneServer.stop(0);
        if (holo != null) holo.close();
        Bootstrap.holo = null;
    }

    @BeforeEach
    void reset() {
        music().stop();
        RECORDER.queue(managed.getIdLong()).clear();
        RECORDER.queue(unmanaged.getIdLong()).clear();
    }

    @Test
    void timedResponseGoesToChannelWithFooterOnceInvokeIsDeleted() throws Exception {
        Message invoke = invoke(managed, "whois");
        Message response = nextResponse(managed);

        assertTrue(deletedWithin(invoke, TIMEOUT), "invoke was not deleted");
        assertNull(response.getMessageReference(), "response replies to the deleted invoke");
        assertEquals(invokedBy(), footer(response));
    }

    @Test
    void repliesWithoutFooterWhenBotCannotDeleteInvoke() throws Exception {
        Message invoke = invoke(unmanaged, "whois");
        Message response = nextResponse(unmanaged);

        assertEquals(invoke.getIdLong(), repliedTo(response));
        assertNull(footer(response));
        assertFalse(deletedWithin(invoke, Duration.ofSeconds(2)), "invoke was deleted without Manage Messages");
    }

    @Test
    void rapidRepeatsNeverReplyToDeletedInvoke() throws Exception {
        for (int i = 0; i < 5; i++) {
            invoke(managed, "whois");
        }
        for (int i = 0; i < 5; i++) {
            Message response = nextResponse(managed);
            assertNull(response.getMessageReference(), "response replies to a deleted invoke");
            assertEquals(invokedBy(), footer(response));
        }
    }

    @Test
    void errorEmbedGetsFooterAndExpires() throws Exception {
        invoke(managed, "stop");
        Message response = nextResponse(managed);

        assertEquals("Error", response.getEmbeds().getFirst().getTitle());
        assertEquals(invokedBy(), footer(response));
        assertTrue(deletedWithin(response, Duration.ofSeconds(45)), "error embed was not deleted after 30 s");
    }

    @Test
    void pingEditKeepsFooter() throws Exception {
        invoke(managed, "ping");
        Message response = nextResponse(managed);
        Message edited = RECORDER.updated(response.getIdLong()).get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

        assertFalse(edited.getEmbeds().getFirst().getDescription().contains("`...`"), "ping was not filled in");
        assertEquals(invokedBy(), footer(edited));
    }

    @Test
    void lastingResultRepliesAndKeepsInvoke() throws Exception {
        Message invoke = invoke(managed, "8ball", "will", "this", "work?");
        Message response = nextResponse(managed);

        assertEquals(invoke.getIdLong(), repliedTo(response));
        assertNotNull(response.getEmbeds().getFirst().getImage(), "8-ball image is missing");
        assertNull(footer(response));
        assertFalse(deletedWithin(invoke, Duration.ofSeconds(2)), "invoke of a lasting result was deleted");
    }

    @Test
    void commandOnRepliedToMessageRepliesToTarget() throws Exception {
        Message target = send(managed.sendMessage("smoke target: hello there"));
        Message invoke = invoke(target.reply(prefix + "uwu"), "uwu");
        Message response = nextResponse(managed);

        assertTrue(deletedWithin(invoke, TIMEOUT), "invoke was not deleted");
        assertEquals(target.getIdLong(), repliedTo(response));
        String note = "\n-# Invoked by " + MarkdownSanitizer.escape(guild.getSelfMember().getEffectiveName());
        assertTrue(response.getContentRaw().endsWith(note), "text reply to the target does not name the invoker");
    }

    @Test
    void errorRemovesKeptInvokeAfterThirtySeconds() throws Exception {
        // Without an id, countdown remove answers with a usage error; countdown keeps the invoke until then
        Message invoke = invoke(managed, "countdown", "remove");
        Message response = nextResponse(managed);

        assertEquals(invoke.getIdLong(), repliedTo(response));
        assertTrue(deletedWithin(response, Duration.ofSeconds(45)), "error was not deleted after 30 s");
        assertTrue(deletedWithin(invoke, TIMEOUT), "invoke was not deleted with the error");
    }

    // JDA throws right away when the bot deletes another user's message without Manage Messages, which would fail invoke()
    @Test
    void errorWithoutManageMessagesLeavesInvokeAlone() throws Exception {
        Message invoke = invoke(unmanaged, "countdown", "remove");
        Message response = nextResponse(unmanaged);

        assertEquals(invoke.getIdLong(), repliedTo(response));
        assertEquals("Error", response.getEmbeds().getFirst().getTitle());
    }

    // A track's position only advances while JDA pulls its frames for an open voice connection
    @Test
    void musicPlaysAtNormalSpeedInVoiceChannel() throws Exception {
        joinVoice();
        String url = toneUrl(60, "speed");
        play(url);

        await(() -> "No audio was sent", () -> position(url) >= 1000);
        long startPosition = position(url);
        long startTime = System.nanoTime();
        await(() -> "Audio stopped at " + position(url) + " ms", () -> position(url) >= startPosition + 5000);
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTime);
        assertTrue(elapsed > 4000 && elapsed < 6500, "5 s of audio took " + elapsed + " ms");
        assertEquals(ConnectionStatus.CONNECTED, guild.getAudioManager().getConnectionStatus());

        invoke(managed, "now");
        MessageEmbed now = nextResponse(managed).getEmbeds().getFirst();
        assertTrue(now.getFields().stream().anyMatch(f -> f.getValue().contains(url)), "now does not link the current track");
    }

    @Test
    void musicQueueCommandsChangeTheQueue() throws Exception {
        joinVoice();
        String first = toneUrl(60, "first");
        String second = toneUrl(60, "second");
        String third = toneUrl(60, "third");
        play(first);
        play(second);
        play(third);
        assertEquals(List.of(second, third), queued());

        invoke(managed, "queue");
        String listed = nextResponse(managed).getEmbeds().getFirst().getDescription();
        assertTrue(listed.contains("#02") && !listed.contains("#03"), "queue does not list two tracks: " + listed);

        invoke(managed, "clone");
        assertEquals("Cloned track", title(nextResponse(managed)));
        assertEquals(List.of(first, second, third), queued());

        invoke(managed, "shuffle");
        assertEquals("Shuffled Queue", title(nextResponse(managed)));
        assertEquals(List.of(first, second, third), queued().stream().sorted().toList());

        String next = queued().getFirst();
        invoke(managed, "skip");
        assertEquals("Skipped Track", title(nextResponse(managed)));
        await(() -> "The track after the skipped one did not play", () -> position(next) >= 1000);
        assertEquals(2, queued().size());

        invoke(managed, "clear");
        assertEquals("Queue Cleared", title(nextResponse(managed)));
        assertEquals(List.of(), queued());
    }

    @Test
    void musicStartsNextTrackAndStops() throws Exception {
        joinVoice();
        String ending = toneUrl(2, "ending");
        String next = toneUrl(60, "next");
        play(ending);
        play(next);
        await(() -> "The next track did not start when the first one ended", () -> position(next) >= 1000);

        invoke(managed, "queue", "history");
        String[] history = nextResponse(managed).getEmbeds().getFirst().getDescription().split("\n");
        assertTrue(history[0].contains(next) && history[1].contains(ending), "history is not newest first");

        invoke(managed, "stop");
        assertEquals("Success", title(nextResponse(managed)));
        assertNull(music().audioPlayer.getPlayingTrack(), "stop left a track playing");

        invoke(managed, "skip");
        assertEquals("Error", title(nextResponse(managed)));
    }

    /** Not a check: saves the responses to the given commands, one per line, for {@code scripts/screenshot.py} to draw. */
    @Test
    @EnabledIfEnvironmentVariable(named = "SCREENSHOT_COMMANDS", matches = "(?s).+")
    void screenshot() {
        assertAll(System.getenv("SCREENSHOT_COMMANDS").lines().map(line -> () -> assertDoesNotThrow(() -> saveResponse(line), line)));
    }

    private static void saveResponse(@NotNull String line) throws Exception {
        String[] words = line.strip().split("\\s+");
        CommandMetadata command = holo.getCommandManager().getCommand(words[0]);
        if (command == null) {
            fail("Unknown command");
        }
        if (Set.of("bug", "suggestion").contains(command.getName())) {
            fail("Refused, because it would open a real GitHub issue");
        }

        RECORDER.queue(managed.getIdLong()).clear();
        invoke(managed, words[0], Arrays.copyOfRange(words, 1, words.length));
        Message response = nextResponse(managed);
        // Time for the bot to edit its response, as ping does, and for Discord to add the image sizes
        Thread.sleep(3000);

        Path dir = Files.createDirectories(Path.of("target", "screenshots"));
        String name = line.strip().replaceAll("[^\\w-]+", "_");
        DataObject json = rawMessage(response).put("_names", names()).put("_prefix", prefix).put("_command", line.strip());
        Files.writeString(dir.resolve(name + ".json"), UPLOAD.matcher(json.toString()).replaceAll(upload -> download(upload.group())));
    }

    /** Returns the file as a data URI, because Discord deletes uploaded files together with the test channel. */
    private static String download(@NotNull String url) {
        try {
            URLConnection connection = URI.create(url).toURL().openConnection();
            try (InputStream in = connection.getInputStream()) {
                return "data:" + connection.getContentType() + ";base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not save an uploaded file", e);
        }
    }

    private static void awaitCommandsRegistered() throws InterruptedException {
        // The bot registers its commands in onReady, which may still run when awaitReady returns
        await(() -> "The bot did not register its commands", () -> holo.getCommandManager() != null);
    }

    private static void await(@NotNull Supplier<String> failure, @NotNull BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, failure);
            Thread.sleep(50);
        }
    }

    /** Connects the bot first, because {@code play} only accepts an invoker in a voice channel, and here the bot is the invoker. */
    private static void joinVoice() throws Exception {
        if (voice == null) {
            toneServer = startToneServer();
            voice = guild.createVoiceChannel("smoke-voice").complete();
            assertTrue(guild.getSelfMember().hasPermission(voice, Permission.VOICE_CONNECT, Permission.VOICE_SPEAK),
                "The test bot needs Connect and Speak");
            guild.getAudioManager().openAudioConnection(voice);
        }
        await(() -> "No voice connection: " + guild.getAudioManager().getConnectionStatus(),
            () -> guild.getAudioManager().getConnectionStatus() == ConnectionStatus.CONNECTED
                && guild.getSelfMember().getVoiceState().inAudioChannel());
    }

    private static void play(@NotNull String url) throws Exception {
        invoke(managed, "play", url);
        MessageEmbed response = nextResponse(managed).getEmbeds().getFirst();
        assertEquals("Added to the queue", response.getTitle(), response.getDescription());
    }

    private static GuildMusicManager music() {
        return PlayerManager.getInstance().getMusicManager(guild);
    }

    /** Returns how many milliseconds of the track have played, or -1 if it isn't the current track. */
    private static long position(@NotNull String url) {
        AudioTrack current = music().audioPlayer.getPlayingTrack();
        return current != null && current.getInfo().uri.equals(url) ? current.getPosition() : -1;
    }

    private static List<String> queued() {
        return music().scheduler.queue.stream().map(track -> track.getInfo().uri).toList();
    }

    private static String toneUrl(int seconds, @NotNull String name) {
        // UrlValidator in play accepts the loopback address, but not "localhost"
        return "http://127.0.0.1:" + toneServer.getAddress().getPort() + "/" + seconds + "/" + name + ".wav";
    }

    /** Serves a tone at {@code /<seconds>/<name>.wav}, so playback doesn't depend on a third-party source. */
    private static HttpServer startToneServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        // A playing track keeps its request open, which would block the default single thread
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            try (exchange) {
                byte[] wav = tone(Integer.parseInt(exchange.getRequestURI().getPath().split("/")[1]));
                exchange.sendResponseHeaders(200, wav.length);
                exchange.getResponseBody().write(wav);
            }
        });
        server.start();
        return server;
    }

    /** Returns a quiet 440 Hz tone as a WAV file. */
    private static byte[] tone(int seconds) throws IOException {
        int rate = 48_000;
        int samples = seconds * rate;
        ByteBuffer pcm = ByteBuffer.allocate(samples * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < samples; i++) {
            pcm.putShort((short) (Math.sin(2 * Math.PI * 440 * i / rate) * 3000));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AudioFormat format = new AudioFormat(rate, 16, 1, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm.array()), format, samples), AudioFileFormat.Type.WAVE, out);
        return out.toByteArray();
    }

    private static Message send(@NotNull MessageCreateAction action) {
        Message message = action.complete();
        SENT_BY_TEST.add(message.getIdLong());
        return message;
    }

    private static Message invoke(@NotNull TextChannel channel, @NotNull String command, String... args) throws Exception {
        String content = args.length == 0 ? prefix + command : prefix + command + " " + String.join(" ", args);
        return invoke(channel.sendMessage(content), command, args);
    }

    /** Posts the command as the bot and runs it the way {@code CommandListener} would for a user. */
    private static Message invoke(@NotNull MessageCreateAction post, @NotNull String command, String... args) throws Exception {
        Message invoke = send(post);
        MessageReceivedEvent event = RECORDER.received(invoke.getIdLong()).get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        ExecutableCommand cmd = (ExecutableCommand) holo.getCommandManager().getCommand(command);
        cmd.execute(new CommandContextFactory().createForMessage(event, command, command, List.of(args), prefix));
        return invoke;
    }

    /** Returns the next message the bot sent in the channel that the test didn't post itself. */
    private static Message nextResponse(@NotNull TextChannel channel) throws InterruptedException {
        BlockingQueue<Message> queue = RECORDER.queue(channel.getIdLong());
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (true) {
            Message message = queue.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            assertNotNull(message, "No response within " + TIMEOUT.toSeconds() + " s");
            if (!SENT_BY_TEST.contains(message.getIdLong())) {
                return message;
            }
        }
    }

    /** Returns the message as Discord's API sends it, because JDA's {@link Message} can't be turned back into JSON. */
    private static DataObject rawMessage(@NotNull Message message) {
        Route.CompiledRoute route = Route.Messages.GET_MESSAGE.compile(message.getChannelId(), message.getId());
        return new RestActionImpl<DataObject>(message.getJDA(), route, (response, _) -> response.getObject()).complete();
    }

    /** Returns what Discord shows for the IDs in a message and leaves out of its JSON. */
    private static DataObject names() {
        DataObject users = DataObject.empty();
        guild.getMembers().forEach(member -> users.put(member.getId(), DataObject.empty()
            .put("name", member.getEffectiveName())
            .put("avatar", member.getEffectiveAvatarUrl())
            .put("color", member.getColorRaw() == Role.DEFAULT_COLOR_RAW ? null : String.format("#%06x", member.getColorRaw() & 0xFFFFFF))));
        DataObject channels = DataObject.empty();
        guild.getChannels().forEach(channel -> channels.put(channel.getId(), channel.getName()));
        DataObject roles = DataObject.empty();
        guild.getRoles().forEach(role -> roles.put(role.getId(), role.getName()));
        return DataObject.empty().put("users", users).put("channels", channels).put("roles", roles);
    }

    private static boolean deletedWithin(@NotNull Message message, @NotNull Duration timeout) throws Exception {
        try {
            RECORDER.deleted(message.getIdLong()).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (TimeoutException e) {
            return false;
        }
    }

    private static long repliedTo(@NotNull Message response) {
        MessageReference reference = response.getMessageReference();
        assertNotNull(reference, "response is not a reply");
        return reference.getMessageIdLong();
    }

    private static @Nullable String footer(@NotNull Message message) {
        MessageEmbed.Footer footer = message.getEmbeds().getFirst().getFooter();
        return footer == null ? null : footer.getText();
    }

    private static @Nullable String title(@NotNull Message message) {
        return message.getEmbeds().getFirst().getTitle();
    }

    private static String invokedBy() {
        return "Invoked by " + guild.getSelfMember().getEffectiveName();
    }

    /** Records the bot's own messages, deletes and edits, so tests can wait for them. */
    private static final class Recorder extends ListenerAdapter {

        private final Map<Long, CompletableFuture<MessageReceivedEvent>> received = new ConcurrentHashMap<>();
        private final Map<Long, BlockingQueue<Message>> byChannel = new ConcurrentHashMap<>();
        private final Map<Long, CompletableFuture<Void>> deleted = new ConcurrentHashMap<>();
        private final Map<Long, CompletableFuture<Message>> updated = new ConcurrentHashMap<>();

        @Override
        public void onMessageReceived(@NotNull MessageReceivedEvent event) {
            if (event.getAuthor().getIdLong() != event.getJDA().getSelfUser().getIdLong()) {
                return;
            }
            received(event.getMessageIdLong()).complete(event);
            queue(event.getChannel().getIdLong()).add(event.getMessage());
        }

        @Override
        public void onMessageDelete(@NotNull MessageDeleteEvent event) {
            deleted(event.getMessageIdLong()).complete(null);
        }

        @Override
        public void onMessageUpdate(@NotNull MessageUpdateEvent event) {
            updated(event.getMessageIdLong()).complete(event.getMessage());
        }

        CompletableFuture<MessageReceivedEvent> received(long messageId) {
            return received.computeIfAbsent(messageId, _ -> new CompletableFuture<>());
        }

        BlockingQueue<Message> queue(long channelId) {
            return byChannel.computeIfAbsent(channelId, _ -> new LinkedBlockingQueue<>());
        }

        CompletableFuture<Void> deleted(long messageId) {
            return deleted.computeIfAbsent(messageId, _ -> new CompletableFuture<>());
        }

        CompletableFuture<Message> updated(long messageId) {
            return updated.computeIfAbsent(messageId, _ -> new CompletableFuture<>());
        }
    }
}
