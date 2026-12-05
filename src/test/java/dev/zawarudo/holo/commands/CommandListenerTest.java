package dev.zawarudo.holo.commands;

import dev.zawarudo.holo.core.command.CommandContext;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CommandListenerTest {

    private final CapturingReply reply = new CapturingReply();
    private final CommandContext ctx = new CommandContext(
        "test", "test", List.of(),
        new FakeInvocation(), reply,
        false, false, "!", null
    );

    @Test
    void reportsUnexpectedErrorToInvoker() {
        CommandListener.runReportingErrors(ctx, _ -> {
            throw new IllegalStateException("boom");
        });

        assertEquals(CommandListener.UNEXPECTED_ERROR, reply.lastError);
    }

    @Test
    void sendsNoErrorWhenCommandSucceeds() {
        CommandListener.runReportingErrors(ctx, c -> c.reply().text("ok"));

        assertEquals("ok", reply.lastText);
        assertNull(reply.lastError);
    }
}
