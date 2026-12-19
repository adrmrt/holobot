package dev.zawarudo.holo.modules.pokemon;

import com.jagrosh.jdautilities.commons.waiter.EventWaiter;
import dev.zawarudo.holo.commands.CapturingReply;
import dev.zawarudo.holo.commands.FakeInvocation;
import dev.zawarudo.holo.commands.games.pokemon.PcCmd;
import dev.zawarudo.holo.commands.games.pokemon.SpawnCmd;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.utils.UserResolver;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.Channel;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static dev.zawarudo.holo.modules.pokemon.SpawnFixture.CHANNEL_ID;
import static org.junit.jupiter.api.Assertions.*;

/** The answers of the spawn and pc commands. */
class PokemonCommandsTest {

    private static final long ASH = 1;

    @TempDir
    Path dir;

    private final CapturingReply reply = new CapturingReply();
    private SpawnFixture f;

    @BeforeEach
    void setUp() throws Exception {
        f = new SpawnFixture(dir);
        f.start();
    }

    @Test
    void spawnAddNeedsReadMessageHistory() {
        f.discord.missing.add(Permission.MESSAGE_HISTORY);

        spawn(f.channel, "add");

        assertTrue(reply.lastError.contains("Read Message History"), reply.lastError);
        assertFalse(f.manager.isSpawnChannel(CHANNEL_ID));
    }

    @Test
    void spawnAddWorksInAnnouncementChannels() {
        spawn(f.discord.changeToAnnouncementChannel(CHANNEL_ID), "add");

        assertNull(reply.lastError);
        assertEquals(f.lastMessage().id, f.wild().messageId());
    }

    @Test
    void failedForcedSpawnIsReported() {
        spawn(f.channel, "add");
        f.imageHostDown = true;

        spawn(f.channel, "random");

        assertTrue(reply.lastError.startsWith("I couldn't spawn the Pokémon."), reply.lastError);
    }

    @Test
    void pcOfUnknownUserIsAnError() throws Exception {
        f.manager.addChannel(f.channel);
        f.catchAs(ASH, "Ash", "Charizard");

        new PcCmd(f.dao, new UserResolver(), new EventWaiter()).execute(context("pc", f.channel, "<@999>"));

        assertTrue(reply.lastError.startsWith("I couldn't find the given user!"), reply.lastError);
    }

    private void spawn(Channel channel, String subcommand) {
        new SpawnCmd(f.manager).execute(context("spawn", channel, subcommand));
    }

    private CommandContext context(String command, Channel channel, String arg) {
        FakeInvocation invocation = new FakeInvocation() {
            @Override
            public User user() {
                return FakeDiscord.user(ASH, "Ash");
            }

            @Override
            public MessageChannelUnion channel() {
                return (MessageChannelUnion) channel;
            }
        };
        return new CommandContext(command, command, List.of(arg), invocation, reply, true, true, "<", null);
    }
}
