package dev.zawarudo.holo.modules.pokemon;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.SelfMember;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.NewsChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.unions.GuildMessageChannelUnion;
import net.dv8tion.jda.api.entities.channel.unions.MessageChannelUnion;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.Response;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.requests.restaction.MessageEditAction;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * An in-memory Discord for the Pokemon tests: one guild whose text channels keep the messages the
 * bot sends, edits and deletes. JDA types are interface proxies that answer only the calls the
 * Pokemon code makes.
 */
final class FakeDiscord {

    /** Returned by an {@link Answer} to make a fluent call return the proxy itself. */
    static final Object SELF = new Object();

    @FunctionalInterface
    interface Answer {
        Object answer(Object[] args) throws Throwable;
    }

    /** A message the bot sent, as it currently looks. */
    static final class FakeMessage {
        final long id;
        final long channelId;
        MessageEmbed embed;
        List<String> buttonIds = List.of();
        boolean edited;
        boolean deleted;
        /** Delay of a scheduled deletion, or -1 if none is scheduled. */
        long deleteAfterSeconds = -1;

        FakeMessage(long id, long channelId) {
            this.id = id;
            this.channelId = channelId;
        }
    }

    final long guildId;
    final Guild guild;
    final JDA jda;
    /** Every message sent, oldest first. */
    final List<FakeMessage> messages = new ArrayList<>();
    /** The permissions the bot lacks in every channel. */
    final Set<Permission> missing = EnumSet.noneOf(Permission.class);
    /** Whether Discord fails to look up messages. */
    boolean down;

    private final Map<Long, StandardGuildMessageChannel> channels = new HashMap<>();
    private long nextMessageId = 1000;

    FakeDiscord(long guildId) {
        this.guildId = guildId;
        SelfMember selfMember = fake(SelfMember.class, Map.of(
            "hasPermission", a -> Collections.disjoint(missing, List.of((Permission[]) a[1]))));
        this.guild = fake(Guild.class, Map.of("getIdLong", _ -> guildId, "getSelfMember", _ -> selfMember));
        this.jda = fake(JDA.class, Map.of(
            "getChannelById", a -> {
                StandardGuildMessageChannel channel = channels.get(toLong(a[1]));
                return ((Class<?>) a[0]).isInstance(channel) ? channel : null;
            },
            "getGuildById", a -> toLong(a[0]) == guildId ? guild : null,
            "getUserById", _ -> null
        ));
    }

    TextChannel addChannel(long channelId) {
        return addChannel(TextChannel.class, channelId);
    }

    /** Replaces the channel with one of the other type and the same id, like JDA does. */
    NewsChannel changeToAnnouncementChannel(long channelId) {
        return addChannel(NewsChannel.class, channelId);
    }

    /** Like in JDA, the channel is also the union types, and calls without the needed permission throw right away. */
    private <T extends StandardGuildMessageChannel> T addChannel(Class<T> type, long channelId) {
        T channel = fake(type, Map.of(
            "getIdLong", _ -> channelId,
            "getGuild", _ -> guild,
            "getJDA", _ -> jda,
            "sendFiles", _ -> {
                require(Permission.MESSAGE_SEND);
                return createAction(channelId);
            },
            "editMessageById", a -> {
                require(Permission.MESSAGE_SEND);
                return action(MessageEditAction.class, () -> edit(toLong(a[0]), (MessageEditData) a[1]));
            },
            "deleteMessageById", a -> {
                require(Permission.VIEW_CHANNEL);
                return action(AuditableRestAction.class, () -> find(toLong(a[0])).deleted = true);
            },
            "retrieveMessageById", a -> {
                require(Permission.MESSAGE_HISTORY);
                return action(RestAction.class, () -> asMessage(find(toLong(a[0]))));
            }
        ), MessageChannelUnion.class, GuildMessageChannelUnion.class);
        channels.put(channelId, channel);
        return channel;
    }

    private void require(Permission permission) {
        if (missing.contains(permission)) {
            throw new InsufficientPermissionException(guild, permission);
        }
    }

    void deleteChannel(long channelId) {
        channels.remove(channelId);
    }

    /** Adds a message as if the bot had sent it before a restart. */
    FakeMessage postEarlier(long channelId) {
        FakeMessage message = new FakeMessage(nextMessageId++, channelId);
        messages.add(message);
        return message;
    }

    FakeMessage message(long messageId) {
        return messages.stream().filter(m -> m.id == messageId).findFirst().orElseThrow();
    }

    List<FakeMessage> messages(long channelId) {
        return messages.stream().filter(m -> m.channelId == channelId).toList();
    }

    static User user(long id, String name) {
        return fake(User.class, Map.of(
            "getIdLong", _ -> id,
            "getName", _ -> name,
            "getEffectiveAvatarUrl", _ -> "https://cdn.discordapp.com/embed/avatars/0.png"
        ));
    }

    /**
     * Creates a proxy of {@code type} that answers the given methods by name. Other default methods
     * run their normal code; other methods return the proxy itself where it fits (fluent setters),
     * otherwise null, 0 or false.
     */
    static <T> T fake(Class<T> type, Map<String, Answer> answers, Class<?>... otherTypes) {
        InvocationHandler handler = (self, method, args) -> {
            Object[] a = args == null ? new Object[0] : args;
            Answer answer = answers.get(method.getName());
            if (answer != null) {
                Object result = answer.answer(a);
                return result == SELF ? self : result;
            }
            return switch (method.getName()) {
                case "equals" -> self == a[0];
                case "hashCode" -> System.identityHashCode(self);
                case "toString" -> "Fake" + type.getSimpleName();
                default -> {
                    if (method.isDefault()) {
                        yield InvocationHandler.invokeDefault(self, method, args);
                    }
                    Class<?> returnType = method.getReturnType();
                    if (returnType != Object.class && returnType.isInstance(self)) {
                        yield self;
                    }
                    yield returnType.isPrimitive() && returnType != void.class ? Array.get(Array.newInstance(returnType, 1), 0) : null;
                }
            };
        };
        Class<?>[] types = Stream.concat(Stream.of(type), Stream.of(otherTypes)).toArray(Class<?>[]::new);
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), types, handler));
    }

    private MessageCreateAction createAction(long channelId) {
        List<MessageEmbed> embeds = new ArrayList<>();
        List<String> buttonIds = new ArrayList<>();
        return fake(MessageCreateAction.class, Map.of(
            "setEmbeds", a -> {
                items(a[0]).forEach(e -> embeds.add((MessageEmbed) e));
                return SELF;
            },
            "addComponents", a -> {
                buttonIds.addAll(buttonIds(items(a[0])));
                return SELF;
            },
            "complete", _ -> {
                FakeMessage message = postEarlier(channelId);
                message.embed = embeds.getFirst();
                message.buttonIds = List.copyOf(buttonIds);
                return asMessage(message);
            }
        ));
    }

    private Message edit(long messageId, MessageEditData data) {
        FakeMessage message = find(messageId);
        message.embed = data.getEmbeds().getFirst();
        message.buttonIds = buttonIds(data.getComponents());
        message.edited = true;
        return asMessage(message);
    }

    private static Message asMessage(FakeMessage message) {
        return fake(Message.class, Map.of(
            "getIdLong", _ -> message.id,
            "delete", _ -> fake(AuditableRestAction.class, Map.of(
                "queue", _ -> message.deleted = true,
                "queueAfter", a -> {
                    message.deleteAfterSeconds = ((TimeUnit) a[1]).toSeconds((long) a[0]);
                    return null;
                }
            ))
        ));
    }

    /** Returns the message, failing like Discord does if it doesn't exist (anymore). */
    private FakeMessage find(long messageId) {
        if (down) {
            throw ErrorResponseException.create(ErrorResponse.SERVER_ERROR, new Response(new IllegalStateException("Server Error"), Set.of()));
        }
        return messages.stream()
            .filter(m -> m.id == messageId && !m.deleted)
            .findFirst()
            .orElseThrow(() -> ErrorResponseException.create(ErrorResponse.UNKNOWN_MESSAGE,
                new Response(new IllegalStateException("Unknown Message"), Set.of())));
    }

    /** A rest action that runs {@code request} when it is completed or queued. */
    @SuppressWarnings("unchecked")
    private static <T> T action(Class<T> type, Callable<?> request) {
        return fake(type, Map.of(
            "complete", _ -> request.call(),
            "queue", a -> {
                Consumer<Object> success = a.length > 0 ? (Consumer<Object>) a[0] : null;
                Consumer<Throwable> failure = a.length > 1 ? (Consumer<Throwable>) a[1] : null;
                Object result;
                try {
                    result = request.call();
                } catch (ErrorResponseException e) {
                    if (failure == null) {
                        throw e;
                    }
                    failure.accept(e);
                    return null;
                }
                if (success != null) {
                    success.accept(result);
                }
                return null;
            }
        ));
    }

    private static List<String> buttonIds(Collection<?> components) {
        return components.stream()
            .flatMap(c -> ((ActionRow) c).getButtons().stream())
            .map(Button::getCustomId)
            .toList();
    }

    /** Varargs arrive as an array, collection overloads as a collection. */
    private static List<?> items(Object arg) {
        return arg instanceof Object[] array ? List.of(array) : List.copyOf((Collection<?>) arg);
    }

    private static long toLong(Object id) {
        return id instanceof Number n ? n.longValue() : Long.parseLong(id.toString());
    }
}
