package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.ChunkPayload;
import de.keksuccino.persephone.networking.wire.MessagePayload;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Handles everything that arrives from one direction. Has to run in the main thread.
 *
 * <p>Nothing in here may throw anything, no matter what the other side sends. Minecraft closes the connection because of exceptions, and errors like {@link StackOverflowError} even crash the server.</p>
 */
final class MessageReceiver<S> {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_LOGGED_NAME_LENGTH = 64;

    private final String modId;
    private final String handshakeName;
    private final MessageRegistry<S> registry;
    private final List<BiConsumer<S, PacketPeer>> readyListeners;

    MessageReceiver(@NotNull String modId, @NotNull String handshakeName, @NotNull MessageRegistry<S> registry, @NotNull List<BiConsumer<S, PacketPeer>> readyListeners) {
        this.modId = modId;
        this.handshakeName = handshakeName;
        this.registry = registry;
        this.readyListeners = List.copyOf(readyListeners);
    }

    void receive(@NotNull CustomPacketPayload payload, @NotNull S source, @NotNull ChannelSession session) {
        String message = switch (payload) {
            case MessagePayload single -> ((single.message() != null) && session.allowsMessage(single.message().length())) ? single.message() : null;
            case ChunkPayload chunk -> session.assemble(chunk);
            default -> null;
        };
        if (message != null) this.receiveMessage(message, source, session);
    }

    private void receiveMessage(@NotNull String message, @NotNull S source, @NotNull ChannelSession session) {
        int separator = message.indexOf(PacketChannel.NAME_SEPARATOR);
        if (separator < 0) return;
        String name = message.substring(0, separator);
        if (name.equals(this.handshakeName)) {
            this.receiveHandshake(message.substring(separator + 1), source, session);
            return;
        }
        MessageRegistry.Incoming<S> type = this.registry.getIncoming(name);
        if (type == null) {
            if (session.allowsLog()) LOGGER.warn("[PERSEPHONE] Ignoring the unknown packet '{}' of the mod '{}' from {}!", toLoggableName(name), this.modId, session.getRemoteName());
            return;
        }
        if (!session.allowsPacket(type)) {
            if (session.allowsLog()) LOGGER.warn("[PERSEPHONE] Ignoring packets '{}' of the mod '{}' from {}, because there are more than {} per second!", name, this.modId, session.getRemoteName(), type.maxPerSecond());
            return;
        }
        try {
            type.handler().handle(message.substring(separator + 1), source, session);
        } catch (Exception | LinkageError | StackOverflowError ex) {
            if (session.allowsLog()) LOGGER.error("[PERSEPHONE] Failed to handle the packet '{}' of the mod '{}' from {}!", name, this.modId, session.getRemoteName(), ex);
        }
    }

    private void receiveHandshake(@NotNull String data, @NotNull S source, @NotNull ChannelSession session) {
        Handshake handshake = session.allowsHandshake() ? this.parseHandshake(data) : null;
        if ((handshake == null) || !session.accept(handshake)) {
            if (session.allowsLog()) LOGGER.warn("[PERSEPHONE] Ignoring an invalid or repeated handshake of the mod '{}' from {}!", this.modId, session.getRemoteName());
            return;
        }
        LOGGER.debug("[PERSEPHONE] The mod '{}' is installed on both sides of the connection to {}.", this.modId, session.getRemoteName());
        session.sendHandshake();
        for (BiConsumer<S, PacketPeer> listener : this.readyListeners) {
            try {
                listener.accept(source, handshake.peer());
            } catch (Exception | LinkageError ex) {
                LOGGER.error("[PERSEPHONE] A listener of the packet channel of the mod '{}' failed!", this.modId, ex);
            }
        }
    }

    @Nullable
    private Handshake parseHandshake(@NotNull String data) {
        try {
            return Handshake.parse(data);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /**
     * The name can be anything, so without this it could add fake lines to the log.
     */
    @NotNull
    private static String toLoggableName(@NotNull String name) {
        String shortName = (name.length() > MAX_LOGGED_NAME_LENGTH) ? name.substring(0, MAX_LOGGED_NAME_LENGTH) : name;
        return shortName.replaceAll("[^\\x20-\\x7E]", "?");
    }

}
