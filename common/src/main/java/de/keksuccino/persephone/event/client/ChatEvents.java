package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.UUID;

/**
 * Events about the chat. They happen at the end of the tick in which the message showed up or got sent.
 *
 * <p>Only messages that really show up in the chat count. So messages of blocked players and everything that the chat options hide are no events, messages that wait because of the chat delay count when they appear, and texts above the
 * hotbar never count.</p>
 *
 * <p><b>Other people write these messages, so never trust them.</b> They can contain everything, also placeholders and formatting codes. Listeners get the text exactly as it is.</p>
 */
public final class ChatEvents {

    /**
     * A message of a player showed up in the chat. That includes the own messages, because the server sends them back, and private messages in both directions. Also happens for messages that the server sends in the name of someone, for
     * example with {@code /say}.
     *
     * <p>A lot of servers send the messages of players as system messages, mostly to change how they look. These are {@link #SYSTEM_MESSAGE_RECEIVED}, and nobody can tell who wrote them.</p>
     */
    public static final EventType<PlayerMessage> MESSAGE_RECEIVED = ClientEvents.<PlayerMessage>builder("chat_message_received", Category.CHAT, Availability.WORLD)
            .variable(Parameter.builder("chat_message_string", ParameterType.TEXT).example("<Steve> Hello!").build(), PlayerMessage::text)
            .variable(Parameter.builder("chat_message_component", ParameterType.TEXT).example("{\"translate\":\"chat.type.text\",\"with\":[\"Steve\",\"Hello!\"]}").build(), PlayerMessage::toJson)
            .variable(Parameter.builder("chat_message_content", ParameterType.TEXT).example("Hello!").build(), PlayerMessage::content)
            .variable(Parameter.builder("sender_name", ParameterType.TEXT).example("Steve").build(), PlayerMessage::senderName)
            .variable(Parameter.builder("sender_uuid", ParameterType.TEXT).example("069a79f4-44e9-4726-a5be-fca90e38aaf5").optional().build(), message -> (message.senderId() != null) ? message.senderId().toString() : "")
            .variable(Parameter.builder("chat_type_key", ParameterType.TEXT).example("minecraft:msg_command_incoming").optional().build(), message -> (message.type() != null) ? message.type().identifier().toString() : "")
            .build();

    /**
     * A message of the server showed up in the chat that isn't from a player, for example because someone joined, or as the answer to a command. Messages that mods send with {@link net.minecraft.client.player.LocalPlayer#sendSystemMessage}
     * count too.
     *
     * <p>Messages that the own game writes directly into the chat don't count, like the ones of debug keys. Listeners can use {@link net.minecraft.client.gui.components.ChatComponent#addClientSystemMessage} to answer without triggering this
     * again.</p>
     */
    public static final EventType<SystemMessage> SYSTEM_MESSAGE_RECEIVED = ClientEvents.<SystemMessage>builder("system_message_received", Category.CHAT, Availability.WORLD)
            .variable(Parameter.builder("system_message_string", ParameterType.TEXT).example("Steve joined the game").build(), SystemMessage::text)
            .variable(Parameter.builder("system_message_component", ParameterType.TEXT).example("{\"translate\":\"multiplayer.player.joined\",\"with\":[\"Steve\"],\"color\":\"yellow\"}").build(), SystemMessage::toJson)
            .legacyIdentifiers("system_message_received_in_chat")
            .build();

    /**
     * The player or a mod sent a normal chat message to the server. The data is the final text, so it has the changes that mods made to it. Commands are no messages. The server can still reject the message, so it only surely exists when
     * it comes back as {@link #MESSAGE_RECEIVED}.
     */
    public static final EventType<String> MESSAGE_SENT = ClientEvents.<String>builder("chat_message_sent", Category.CHAT, Availability.WORLD)
            .variable(Parameter.builder("chat_message_string", ParameterType.TEXT).example("Hello!").build(), message -> message)
            .variable(Parameter.builder("chat_message_component", ParameterType.TEXT).example("\"Hello!\"").build(), message -> ComponentConverter.toJson(Component.literal(message)))
            .build();

    private ChatEvents() {
    }

    static void registerAll() {
        ClientEvents.register(MESSAGE_RECEIVED, SYSTEM_MESSAGE_RECEIVED, MESSAGE_SENT);
    }

    /**
     * @param message Everything that the chat shows, so mostly also the name of the sender.
     * @param text The same as text, in the language that the game had at that moment. Formatting codes that the server wrote into it stay there.
     * @param content Only what the sender wrote, without their name and without the changes that servers make to the look of messages. Words that the server censors for this player are {@code #} characters.
     * @param senderId NULL if the server sent the message in the name of someone.
     * @param senderName Can be any text if there is no {@code senderId}, for example {@code Server}.
     * @param type Tells what kind of message it is, for example {@link ChatType#MSG_COMMAND_INCOMING} for a private one. NULL if the server uses its own type without an ID.
     * @param registries What was in the registries of the world, for {@link #toJson()}. NULL if the player was in no world.
     */
    public record PlayerMessage(@NotNull Component message, @NotNull String text, @NotNull String content, @Nullable UUID senderId, @NotNull String senderName, @Nullable ResourceKey<ChatType> type, @Nullable HolderLookup.Provider registries) {

        /**
         * Converts the message to JSON, also after leaving the world that it comes from. See {@link ComponentConverter#toJson(Component, HolderLookup.Provider)} for what stays in there.
         */
        @NotNull
        public String toJson() {
            return ComponentConverter.toJson(this.message, this.registries);
        }

    }

    /**
     * @param text The message as text, in the language that the game had at that moment. Formatting codes that the server wrote into it stay there.
     * @param registries What was in the registries of the world, for {@link #toJson()}. NULL if the player was in no world.
     */
    public record SystemMessage(@NotNull Component message, @NotNull String text, @Nullable HolderLookup.Provider registries) {

        /**
         * @see PlayerMessage#toJson()
         */
        @NotNull
        public String toJson() {
            return ComponentConverter.toJson(this.message, this.registries);
        }

    }

}
