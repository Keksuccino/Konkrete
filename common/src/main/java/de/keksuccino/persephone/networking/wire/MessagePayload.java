package de.keksuccino.persephone.networking.wire;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;

/**
 * A complete message. The body has two texts, each one with its length in bytes as VarInt in front of it: the direction and the message.
 */
@ApiStatus.Internal
public final class MessagePayload implements CustomPacketPayload {

    private final Type<MessagePayload> type;
    private final String direction;
    /** NULL if the other side sent something invalid. */
    @Nullable
    private final String message;

    MessagePayload(@NotNull Type<MessagePayload> type, @NotNull String direction, @Nullable String message) {
        this.type = type;
        this.direction = direction;
        this.message = message;
    }

    /**
     * Never throws an exception and always reads the whole body, because Minecraft closes the connection otherwise.
     */
    @NotNull
    static MessagePayload read(@NotNull Type<MessagePayload> type, @NotNull FriendlyByteBuf buffer) {
        int end = buffer.writerIndex();
        try {
            // The other side can write everything into the direction, so nothing may ever use it. It only exists because the format has it.
            String direction = StrictUtf8.read(buffer, WireLimits.MAX_DIRECTION_BYTES);
            String message = StrictUtf8.read(buffer, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
            if (!buffer.isReadable()) return new MessagePayload(type, direction, message);
        } catch (CharacterCodingException | RuntimeException ignore) {
            // Handled below
        } finally {
            buffer.readerIndex(end);
        }
        return new MessagePayload(type, "", null);
    }

    void write(@NotNull FriendlyByteBuf buffer) {
        if (this.message == null) throw new IllegalStateException("Can't send an invalid message");
        buffer.writeUtf(this.direction, WireLimits.MAX_DIRECTION_BYTES);
        buffer.writeUtf(this.message, WireLimits.MAX_SINGLE_MESSAGE_BYTES);
    }

    /**
     * @return NULL if the other side sent something invalid.
     */
    @Nullable
    public String message() {
        return this.message;
    }

    @Override
    @NotNull
    public Type<MessagePayload> type() {
        return this.type;
    }

}
