package de.keksuccino.persephone.networking;

import de.keksuccino.persephone.networking.wire.WireLimits;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;
import java.util.List;

/**
 * A packet that already got converted, so it can get sent to many players without doing that again.
 */
final class OutgoingPacket {

    private static final Logger LOGGER = LogManager.getLogger();

    @Nullable
    private final List<CustomPacketPayload> payloads;
    private final PacketSendResult failure;

    private OutgoingPacket(@Nullable List<CustomPacketPayload> payloads, @NotNull PacketSendResult failure) {
        this.payloads = payloads;
        this.failure = failure;
    }

    /**
     * @param prefix Gets added in front of the converted packet.
     */
    @NotNull
    static <T> OutgoingPacket encode(@NotNull PacketChannel channel, @NotNull String direction, @NotNull String name, @NotNull String prefix, @NotNull PacketCodec<T> codec, @NotNull T packet) {
        try {
            return text(channel, direction, name, prefix + codec.encode(packet));
        } catch (Exception | StackOverflowError ex) {
            LOGGER.error("[PERSEPHONE] Failed to convert the packet '{}' of the mod '{}'!", name, channel.getModId(), ex);
            return new OutgoingPacket(null, PacketSendResult.FAILED);
        }
    }

    @NotNull
    static OutgoingPacket text(@NotNull PacketChannel channel, @NotNull String direction, @NotNull String name, @NotNull String text) {
        int maxBytes = direction.equals(WireLimits.TO_SERVER) ? channel.getMaxBytesFromClients() : WireLimits.MAX_MESSAGE_BYTES;
        try {
            List<CustomPacketPayload> payloads = channel.getPayloadFormat().split(direction, name + PacketChannel.NAME_SEPARATOR + text, maxBytes);
            if (payloads != null) return new OutgoingPacket(payloads, PacketSendResult.SENT);
            LOGGER.warn("[PERSEPHONE] The packet '{}' of the mod '{}' is too large to get sent! The limit is {} bytes.", name, channel.getModId(), maxBytes);
            return new OutgoingPacket(null, PacketSendResult.TOO_LARGE);
        } catch (CharacterCodingException ex) {
            LOGGER.error("[PERSEPHONE] The packet '{}' of the mod '{}' can't get sent, because it contains broken text, for example a half emoji!", name, channel.getModId());
            return new OutgoingPacket(null, PacketSendResult.FAILED);
        }
    }

    @NotNull
    PacketSendResult sendTo(@NotNull ChannelSession session) {
        return (this.payloads != null) ? session.send(this.payloads) : this.failure;
    }

}
