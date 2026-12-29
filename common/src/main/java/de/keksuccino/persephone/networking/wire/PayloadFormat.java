package de.keksuccino.persephone.networking.wire;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The two payload types of a channel. The bodies always have the same format, only the IDs are different for each mod. These are part of the network format, so they can never change.
 */
@ApiStatus.Internal
public final class PayloadFormat {

    private final CustomPacketPayload.Type<MessagePayload> messageType;
    private final CustomPacketPayload.Type<ChunkPayload> chunkType;
    private final StreamCodec<FriendlyByteBuf, MessagePayload> messageCodec;
    private final StreamCodec<FriendlyByteBuf, ChunkPayload> chunkCodec;

    public PayloadFormat(@NotNull String modId) {
        this.messageType = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(modId, "packet"));
        this.chunkType = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(modId, "packet_chunk"));
        this.messageCodec = CustomPacketPayload.codec(MessagePayload::write, buffer -> MessagePayload.read(this.messageType, buffer));
        this.chunkCodec = CustomPacketPayload.codec(ChunkPayload::write, buffer -> ChunkPayload.read(this.chunkType, buffer));
    }

    /**
     * Messages up to 30 KiB get sent as one payload, larger ones as chunks.
     *
     * @param direction {@link WireLimits#TO_SERVER} or {@link WireLimits#TO_CLIENT}.
     * @return NULL if the message is larger than {@code maxBytes}.
     * @throws CharacterCodingException If the message has only one half of an emoji or similar character.
     */
    @Nullable
    public List<CustomPacketPayload> split(@NotNull String direction, @NotNull String message, int maxBytes) throws CharacterCodingException {
        return this.split(direction, message, maxBytes, UUID::randomUUID);
    }

    @Nullable
    List<CustomPacketPayload> split(@NotNull String direction, @NotNull String message, int maxBytes, @NotNull Supplier<UUID> messageIds) throws CharacterCodingException {
        int messageBytes = StrictUtf8.countBytes(message, maxBytes);
        if (messageBytes == StrictUtf8.TOO_LONG) return null;
        if (messageBytes <= WireLimits.MAX_SINGLE_MESSAGE_BYTES) return List.of(new MessagePayload(this.messageType, direction, message));
        byte[] encoded = message.getBytes(StandardCharsets.UTF_8);
        UUID messageId = messageIds.get();
        int count = ChunkPayload.countChunks(messageBytes);
        List<CustomPacketPayload> chunks = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int start = i * WireLimits.MAX_CHUNK_DATA_BYTES;
            byte[] data = Arrays.copyOfRange(encoded, start, Math.min(start + WireLimits.MAX_CHUNK_DATA_BYTES, messageBytes));
            chunks.add(new ChunkPayload(this.chunkType, messageId, messageBytes, i, count, data));
        }
        return chunks;
    }

    @NotNull
    public CustomPacketPayload.Type<MessagePayload> messageType() {
        return this.messageType;
    }

    @NotNull
    public CustomPacketPayload.Type<ChunkPayload> chunkType() {
        return this.chunkType;
    }

    @NotNull
    public StreamCodec<FriendlyByteBuf, MessagePayload> messageCodec() {
        return this.messageCodec;
    }

    @NotNull
    public StreamCodec<FriendlyByteBuf, ChunkPayload> chunkCodec() {
        return this.chunkCodec;
    }

}
