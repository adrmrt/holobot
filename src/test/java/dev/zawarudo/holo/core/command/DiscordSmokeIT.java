package dev.zawarudo.holo.core.command;

import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.BotConfig;
import dev.zawarudo.holo.core.Holo;
import dev.zawarudo.holo.database.Database;
import dev.zawarudo.holo.database.FlywayMigrator;
import io.github.cdimascio.dotenv.Dotenv;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.MessageReference;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.message.MessageDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
 * <p>The test creates two temporary channels and deletes them afterward.
 * See {@code docs/smoke-test.md} for the test bot's setup, its permissions and the run command.
 */
class DiscordSmokeIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final Recorder RECORDER = new Recorder();
    private static final Set<Long> SENT_BY_TEST = ConcurrentHashMap.newKeySet();

    private static Holo holo;
    private static Guild guild;
    private static String prefix;
    /** The bot may delete messages here. */
    private static TextChannel managed;
    /** The bot may not delete messages here, so responses reply to the invoke. */
    private static TextChannel unmanaged;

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
            .mce2RconPassword(env.get("MCE2_RCON_PASSWORD", ""))
            .mce2RconPort(Integer.parseInt(env.get("MCE2_RCON_PORT", "25575")))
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
        if (holo != null) holo.close();
        Bootstrap.holo = null;
    }

    @BeforeEach
    void forgetEarlierResponses() {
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

    private static void awaitCommandsRegistered() throws InterruptedException {
        // The bot registers its commands in onReady, which may still run when awaitReady returns
        long deadline = System.nanoTime() + TIMEOUT.toNanos();
        while (holo.getCommandManager() == null) {
            assertTrue(System.nanoTime() < deadline, "The bot did not register its commands");
            Thread.sleep(200);
        }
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
