package dev.zawarudo.holo.commands.image;

import dev.zawarudo.holo.commands.CapturingReply;
import dev.zawarudo.holo.commands.FakeInvocation;
import dev.zawarudo.holo.core.command.CommandContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AoCStatsCmdTest {

    @ParameterizedTest
    @ValueSource(strings = {"2014", "2999", "abc"})
    void invalidYear_showsError(String arg) {
        CapturingReply reply = new CapturingReply();
        CommandContext ctx = new CommandContext(
            "aoc", "aoc", List.of(arg),
            new FakeInvocation(), reply,
            false, false, "!", null
        );

        new AoCStatsCmd().execute(ctx);

        assertNotNull(reply.lastError);
        assertTrue(reply.lastError.startsWith("Please provide a year between 2015 and "));
    }
}
