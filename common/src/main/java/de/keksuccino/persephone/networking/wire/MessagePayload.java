package de.keksuccino.persephone.networking.wire;

import io.netty.buffer.ByteBufUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;

/**
 * A complete message. The body is the text of the message, with its length in bytes as VarInt in front of it.
 */
@ApiStatus.Internal
public final class MessagePayload implements CustomPacketPayload {

    private final Type<MessagePayload> type;
    /** NULL if the other side sent something invalid. */
    @Nullable
    private final String message;

    MessagePayload(@NotNull Type<MessagePayload> type, @Nullable String message) {
        this.type = type;
        this.message = message;
    }

    /**
     * Never throws an exception and always reads the whole body, because Minecraft closes the connection otherwise.
     */
    @NotNull
    static MessagePayload read(@NotNull Type<MessagePayload> type, @NotNull FriendlyByteBuf buffer) {
        int end = buffer.writerIndex();
        try {
            String message = StrictUtf8.read(buffer, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
            if (!buffer.isReadable()) return new MessagePayload(type, message);
        } catch (CharacterCodingException | RuntimeException ignore) {
            // Handled below
        } finally {
            buffer.readerIndex(end);
        }
        return new MessagePayload(type, null);
    }

    void write(@NotNull FriendlyByteBuf buffer) {
        if (this.message == null) throw new IllegalStateException("Can't send an invalid message");
        buffer.writeUtf(this.message, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
    }

    /**
     * @return NULL if the other side sent something invalid.
     */
    @Nullable
    public String message() {
        return this.message;
    }

    /**
     * @return How many bytes the message needs in the network. That can be up to 3 times more than its characters. 0 if the other side sent something invalid.
     */
    public int countBytes() {
        return (this.message != null) ? ByteBufUtil.utf8Bytes(this.message) : 0;
    }

    @Override
    @NotNull
    public Type<MessagePayload> type() {
        return this.type;
    }

}
