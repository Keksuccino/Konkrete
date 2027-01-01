package de.keksuccino.persephone.event.client;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.resources.ResourceKey;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/**
 * Finds out which messages really show up in the chat, and tells the listeners of {@link ChatEvents} about them. Gets called by the game, never call this yourself.
 *
 * <p>Two parts of the game have to work together for that. The code that handles messages knows who wrote them, but messages can wait because of the chat delay, and options, blocked players and other mods can hide or change them. The
 * chat itself only gets the messages that it really shows, but doesn't know who wrote them. So this remembers the sender while the game handles a message, and only tells about it if it arrives in the chat.</p>
 */
@ApiStatus.Internal
public final class ChatMessageTracker {

    /** Creates the data for the message of a player that the game handles right now, from what the chat shows and the registries of the world. Only gets used in the main thread. */
    @Nullable
    private static BiFunction<Component, HolderLookup.Provider, ChatEvents.PlayerMessage> handledMessage;

    private ChatMessageTracker() {
    }

    /**
     * @param handler Shows the message in the chat if nothing speaks against it. Can run later, or never.
     * @return Has to run instead of the handler.
     */
    @NotNull
    public static BooleanSupplier trackPlayerMessage(@NotNull BooleanSupplier handler, @NotNull PlayerChatMessage message, @NotNull GameProfile sender, @NotNull ChatType.Bound type) {
        return track(handler, (shown, registries) -> {
            // Some servers hide bad words, and the original text still has them
            String text = Objects.requireNonNullElse(message.filterMask().apply(message.signedContent()), "");
            return new ChatEvents.PlayerMessage(shown, shown.getString(), text, sender.id(), sender.name(), getKey(type), registries);
        });
    }

    /**
     * For messages that the server sends in the name of someone. Works like {@link #trackPlayerMessage}.
     */
    @NotNull
    public static BooleanSupplier trackUnsignedMessage(@NotNull BooleanSupplier handler, @NotNull Component message, @NotNull ChatType.Bound type) {
        return track(handler, (shown, registries) -> new ChatEvents.PlayerMessage(shown, shown.getString(), message.getString(), null, type.name().getString(), getKey(type), registries));
    }

    @NotNull
    private static BooleanSupplier track(@NotNull BooleanSupplier handler, @NotNull BiFunction<Component, HolderLookup.Provider, ChatEvents.PlayerMessage> data) {
        return () -> {
            BiFunction<Component, HolderLookup.Provider, ChatEvents.PlayerMessage> previous = handledMessage;
            handledMessage = data;
            try {
                return handler.getAsBoolean();
            } finally {
                handledMessage = previous;
            }
        };
    }

    /**
     * @return NULL if the server defined the type only for this message.
     */
    @Nullable
    private static ResourceKey<ChatType> getKey(@NotNull ChatType.Bound type) {
        return type.chatType().unwrapKey().orElse(null);
    }

    /**
     * @param registries NULL if the player is in no world.
     */
    public static void onShown(@NotNull Component message, @NotNull GuiMessageSource source, @Nullable HolderLookup.Provider registries) {
        switch (source) {
            // Without a handled message, it's only a notice that the game couldn't verify a message
            case PLAYER -> {
                if ((handledMessage != null) && ChatEvents.MESSAGE_RECEIVED.hasListeners()) fireAfterTick(ChatEvents.MESSAGE_RECEIVED, handledMessage.apply(message, registries));
            }
            case SYSTEM_SERVER -> {
                if (ChatEvents.SYSTEM_MESSAGE_RECEIVED.hasListeners()) fireAfterTick(ChatEvents.SYSTEM_MESSAGE_RECEIVED, new ChatEvents.SystemMessage(message, message.getString(), registries));
            }
            // Listeners can write these as an answer, so they must not be an event again
            case SYSTEM_CLIENT -> {}
        }
    }

    public static void onSent(@NotNull String message) {
        if (ChatEvents.MESSAGE_SENT.hasListeners()) fireAfterTick(ChatEvents.MESSAGE_SENT, message);
    }

    /**
     * Messages show up at all kinds of moments, also while the game leaves a world. Listeners can leave the world, open screens or write messages too, so they have to wait until the game is done with everything. Messages that come from
     * listeners wait for the next tick, so setups that answer each other can't freeze the game.
     *
     * <p>Unlike {@link EndOfTick}, this also works if the player isn't in the world anymore, because the last message of a server can be an important one.</p>
     */
    private static <T> void fireAfterTick(@NotNull EventType<T> event, @NotNull T data) {
        ClientExecutor.TICK_END.execute(() -> event.fire(data));
    }

}
