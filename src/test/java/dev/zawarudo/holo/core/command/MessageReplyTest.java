package dev.zawarudo.holo.core.command;

import dev.zawarudo.holo.commands.FakeInvocation;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class MessageReplyTest {

    private static final Set<String> SENDS = Set.of("reply", "sendMessage", "replyEmbeds", "sendMessageEmbeds", "replyFiles", "sendFiles");
    private static final MessageEmbed EMBED = new EmbedBuilder().setDescription("hi").build();

    /** Every call on a fake, as "fake.method", in order. */
    private final List<String> calls = new ArrayList<>();
    /** The embeds of the last message sent with embeds, and the first of them. */
    private List<MessageEmbed> sentEmbeds;
    private MessageEmbed sent;
    private String sentText;

    @Test
    void repliesWithoutFooterWhileInvokeExists() {
        new MessageReply(invocation(false)).embed(new EmbedBuilder().setDescription("hi"));

        assertEquals(List.of("message.replyEmbeds"), sends());
        assertNull(sent.getFooter());
    }

    @Test
    void sendsToChannelWithInvokerFooterOnceInvokeIsDeleted() {
        new MessageReply(invocation(true)).embed(new EmbedBuilder().setDescription("hi"));

        assertEquals(List.of("channel.sendMessageEmbeds"), sends());
        assertEquals("Invoked by Holo", sent.getFooter().getText());
    }

    @Test
    void keepsFooterTheCommandSet() {
        new MessageReply(invocation(true)).embed(new EmbedBuilder().setDescription("hi").setFooter("Page 1/2"));

        assertEquals("Page 1/2", sent.getFooter().getText());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void textRepliesUntilInvokeIsDeleted(boolean invokeDeleted) {
        new MessageReply(invocation(invokeDeleted)).text("hi");

        assertEquals(List.of(invokeDeleted ? "channel.sendMessage" : "message.reply"), sends());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void fileRepliesUntilInvokeIsDeleted(boolean invokeDeleted) {
        new MessageReply(invocation(invokeDeleted)).file(FileUpload.fromData(new byte[0], "result.png"));

        assertEquals(List.of(invokeDeleted ? "channel.sendFiles" : "message.replyFiles"), sends());
    }

    @Test
    void timedEmbedGetsFooterAndDeletesItself() {
        new MessageReply(invocation(true)).embed(EMBED, ResponseLifetime.ACKNOWLEDGEMENT);

        assertEquals("Invoked by Holo", sent.getFooter().getText());
        assertTrue(calls.contains("sent.delete.queueAfter(30 SECONDS)"), calls::toString);
    }

    @Test
    void errorEmbedDeletesItselfAndInvokeAfterThirtySeconds() {
        new MessageReply(invocation(false)).errorEmbed("Something broke");

        assertEquals("Error", sent.getTitle());
        assertEquals(List.of("message.replyEmbeds"), sends());
        assertTrue(calls.contains("sent.delete.queueAfter(30 SECONDS)"), calls::toString);
        assertTrue(calls.contains("message.delete.queueAfter(30 SECONDS)"), calls::toString);
    }

    @Test
    void errorEmbedLeavesAlreadyDeletedInvokeAlone() {
        new MessageReply(invocation(true)).errorEmbed("Something broke");

        assertEquals(List.of("channel.sendMessageEmbeds"), sends());
        assertTrue(calls.contains("sent.delete.queueAfter(30 SECONDS)"), calls::toString);
        assertFalse(calls.contains("message.delete.queueAfter(30 SECONDS)"), calls::toString);
    }

    // In a DM or without Manage Messages, JDA's delete() throws right away, so the error must not call it
    @Test
    void errorEmbedLeavesInvokeAloneWhenBotMayNotDeleteIt() {
        new MessageReply(invocation(false, false)).errorEmbed("Something broke");

        assertEquals(List.of("message.replyEmbeds"), sends());
        assertTrue(calls.contains("sent.delete.queueAfter(30 SECONDS)"), calls::toString);
        assertFalse(calls.contains("message.delete"), calls::toString);
    }

    @Test
    void errorEmbedStaysInDm() {
        new MessageReply(invocation(false, false, false)).errorEmbed("Something broke");

        assertEquals(List.of("message.replyEmbeds"), sends());
        assertFalse(calls.stream().anyMatch(call -> call.contains("delete")), calls::toString);
    }

    @Test
    void textNamesInvokerAfterInvokeIsDeleted() {
        new MessageReply(invocation(false)).text("hi");
        assertEquals("hi", sentText);

        new MessageReply(invocation(true)).text("hi");
        assertEquals("hi\n-# Invoked by Holo", sentText);
    }

    // A full chunk of a long text goes without the note rather than over Discord's limit
    @Test
    void textTooLongForNoteGoesWithoutIt() {
        String full = "a".repeat(Message.MAX_CONTENT_LENGTH);
        new MessageReply(invocation(true)).text(full);

        assertEquals(full, sentText);
    }

    @Test
    void replyToTargetNamesInvoker() {
        CommandContext.Reply toTarget = new MessageReply(invocation(false)).to(fake(Message.class, "target"));

        toTarget.embed(new EmbedBuilder().setDescription("hi"));
        assertEquals("Invoked by Holo", sent.getFooter().getText());

        toTarget.text("hi");
        assertEquals("hi\n-# Invoked by Holo", sentText);

        assertEquals(List.of("target.replyEmbeds", "target.reply"), sends());
    }

    // The error is for the invoker, and the invoker's message goes with it, never the target
    @Test
    void errorOfReplyToTargetGoesToInvoke() {
        new MessageReply(invocation(false)).to(fake(Message.class, "target")).errorEmbed("Something broke");

        assertEquals(List.of("message.replyEmbeds"), sends());
        assertTrue(calls.contains("message.delete.queueAfter(30 SECONDS)"), calls::toString);
        assertFalse(calls.contains("target.delete.queueAfter(30 SECONDS)"), calls::toString);
    }

    @Test
    void embedsGoInOneMessageWithFootersAndDeleteThemselves() {
        MessageEmbed second = new EmbedBuilder().setDescription("second").build();
        new MessageReply(invocation(true)).embeds(List.of(EMBED, second), ResponseLifetime.LONG);

        assertEquals(List.of("channel.sendMessageEmbeds"), sends());
        assertEquals(2, sentEmbeds.size());
        sentEmbeds.forEach(embed -> assertEquals("Invoked by Holo", embed.getFooter().getText()));
        assertTrue(calls.contains("sent.delete.queueAfter(5 MINUTES)"), calls::toString);
    }

    /** Returns the calls that sent a message, such as "message.reply". */
    private List<String> sends() {
        return calls.stream().filter(call -> SENDS.contains(call.substring(call.lastIndexOf('.') + 1))).toList();
    }

    private CommandContext.Invocation invocation(boolean invokeDeleted) {
        return invocation(invokeDeleted, true);
    }

    private CommandContext.Invocation invocation(boolean invokeDeleted, boolean canDeleteInvoke) {
        return invocation(invokeDeleted, canDeleteInvoke, true);
    }

    private CommandContext.Invocation invocation(boolean invokeDeleted, boolean canDeleteInvoke, boolean inGuild) {
        return new FakeInvocation() {
            @Override
            public boolean inGuild() {
                return inGuild;
            }

            @Override
            public boolean canDeleteInvoke() {
                return canDeleteInvoke;
            }

            @Override
            public MessageChannelUnion channel() {
                return fake(MessageChannelUnion.class, "channel");
            }

            @Override
            public Message message() {
                return fake(Message.class, "message");
            }

            @Override
            public Member member() {
                return fake(Member.class, "member");
            }

            @Override
            public User user() {
                return fake(User.class, "user");
            }

            @Override
            public boolean invokeDeleted() {
                return invokeDeleted;
            }
        };
    }

    @SuppressWarnings("unchecked")
    private <T> T fake(Class<T> type, String name) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) ->
            switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> name;
                default -> answer(proxy, name, method.getName(), args);
            });
    }

    /** Records the call and answers it the way Discord would, as far as MessageReply needs; anything else returns {@code null}. */
    @SuppressWarnings("unchecked")
    private Object answer(Object proxy, String name, String method, Object[] args) {
        if (method.equals("queueAfter")) {
            calls.add(name + ".queueAfter(" + args[0] + " " + args[1] + ")");
            return null;
        }
        calls.add(name + "." + method);
        return switch (method) {
            case "replyEmbeds", "sendMessageEmbeds" -> {
                sentEmbeds = List.copyOf((Collection<MessageEmbed>) args[0]);
                sent = sentEmbeds.getFirst();
                yield fake(MessageCreateAction.class, "action");
            }
            case "reply", "sendMessage" -> {
                sentText = args[0].toString();
                yield fake(MessageCreateAction.class, "action");
            }
            case "replyFiles", "sendFiles" -> fake(MessageCreateAction.class, "action");
            case "addFiles" -> proxy;
            // Discord accepts the message, so the success callback gets the sent message
            case "queue" -> {
                if (args != null && args.length > 0 && args[0] instanceof Consumer<?> success) {
                    ((Consumer<Message>) success).accept(fake(Message.class, "sent"));
                }
                yield null;
            }
            case "delete" -> fake(AuditableRestAction.class, name + ".delete");
            case "getEffectiveName" -> "Holo";
            case "getEffectiveAvatarUrl" -> "https://example.com/holo.png";
            default -> null;
        };
    }
}
