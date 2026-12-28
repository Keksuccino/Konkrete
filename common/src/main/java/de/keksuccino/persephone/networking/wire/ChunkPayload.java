package de.keksuccino.persephone.networking.wire;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.UUID;

/**
 * A part of a message that is too large for one {@link MessagePayload}. The header has a version byte, the ID of the message, the size of the whole message, the index of this part, the count of parts
 * and the size of this part. The bytes after it can start and end in the middle of a character.
 */
@ApiStatus.Internal
public final class ChunkPayload implements CustomPacketPayload {

    static final int HEADER_BYTES = 33;

    private final Type<ChunkPayload> type;
    /** NULL if the payload was too broken to read it. */
    @Nullable
    private final UUID messageId;
    private final int messageBytes;
    private final int index;
    private final int count;
    /** NULL if the other side sent something invalid. Gets shared without copying it, so nothing may ever change it. */
    private final byte @Nullable [] data;

    ChunkPayload(@NotNull Type<ChunkPayload> type, @Nullable UUID messageId, int messageBytes, int index, int count, byte @Nullable [] data) {
        this.type = type;
        this.messageId = messageId;
        this.messageBytes = messageBytes;
        this.index = index;
        this.count = count;
        this.data = data;
    }

    static int countChunks(int messageBytes) {
        return (messageBytes + WireLimits.MAX_CHUNK_DATA_BYTES - 1) / WireLimits.MAX_CHUNK_DATA_BYTES;
    }

    /**
     * Never throws an exception and always reads the whole body, because Minecraft closes the connection otherwise.
     */
    @NotNull
    static ChunkPayload read(@NotNull Type<ChunkPayload> type, @NotNull FriendlyByteBuf buffer) {
        int end = buffer.writerIndex();
        UUID messageId = null;
        try {
            if (buffer.readableBytes() >= HEADER_BYTES) {
                int version = buffer.readUnsignedByte();
                messageId = new UUID(buffer.readLong(), buffer.readLong());
                int messageBytes = buffer.readInt();
                int index = buffer.readInt();
                int count = buffer.readInt();
                int dataBytes = buffer.readInt();
                // Everything gets checked before allocating the array, because these numbers can be anything
                if ((version == WireLimits.CHUNK_VERSION) && (dataBytes == buffer.readableBytes()) && isValid(messageBytes, index, count, dataBytes)) {
                    byte[] data = new byte[dataBytes];
                    buffer.readBytes(data);
                    return new ChunkPayload(type, messageId, messageBytes, index, count, data);
                }
            }
        } finally {
            buffer.readerIndex(end);
        }
        return new ChunkPayload(type, messageId, 0, 0, 0, null);
    }

    /**
     * There is only one valid way to split a message of a certain size, so nobody can use many tiny parts to make the other side do needless work.
     */
    private static boolean isValid(int messageBytes, int index, int count, int dataBytes) {
        if ((messageBytes <= WireLimits.MAX_SINGLE_MESSAGE_BYTES) || (messageBytes > WireLimits.MAX_MESSAGE_BYTES)) return false;
        if ((count != countChunks(messageBytes)) || (index < 0) || (index >= count)) return false;
        return dataBytes == ((index == (count - 1)) ? (messageBytes - (index * WireLimits.MAX_CHUNK_DATA_BYTES)) : WireLimits.MAX_CHUNK_DATA_BYTES);
    }

    void write(@NotNull FriendlyByteBuf buffer) {
        if ((this.messageId == null) || (this.data == null)) throw new IllegalStateException("Can't send an invalid part of a message");
        buffer.writeByte(WireLimits.CHUNK_VERSION);
        buffer.writeLong(this.messageId.getMostSignificantBits());
        buffer.writeLong(this.messageId.getLeastSignificantBits());
        buffer.writeInt(this.messageBytes);
        buffer.writeInt(this.index);
        buffer.writeInt(this.count);
        buffer.writeInt(this.data.length);
        buffer.writeBytes(this.data);
    }

    @Nullable
    UUID messageId() {
        return this.messageId;
    }

    int messageBytes() {
        return this.messageBytes;
    }

    int index() {
        return this.index;
    }

    int count() {
        return this.count;
    }

    byte @Nullable [] data() {
        return this.data;
    }

    @Override
    @NotNull
    public Type<ChunkPayload> type() {
        return this.type;
    }

}
