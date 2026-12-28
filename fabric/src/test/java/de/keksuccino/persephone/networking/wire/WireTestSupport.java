package de.keksuccino.persephone.networking.wire;

import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Converts payloads into the bytes that get sent and back.
 */
public final class WireTestSupport {

    static final PayloadFormat FORMAT = new PayloadFormat(Identifier.parse("test:packet"), Identifier.parse("test:packet_chunk"), "1");

    private WireTestSupport() {
    }

    public static byte[] encode(PayloadFormat format, CustomPacketPayload payload) {
        return write(buffer -> {
            if (payload instanceof MessagePayload message) {
                format.messageCodec().encode(buffer, message);
            } else {
                format.chunkCodec().encode(buffer, (ChunkPayload) payload);
            }
        });
    }

    /**
     * Also checks that nothing is left in the buffer, because Minecraft would close the connection then.
     */
    public static CustomPacketPayload decode(PayloadFormat format, CustomPacketPayload.Type<?> type, byte[] bytes) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        CustomPacketPayload payload = type.equals(format.messageType()) ? format.messageCodec().decode(buffer) : format.chunkCodec().decode(buffer);
        assertEquals(0, buffer.readableBytes());
        assertEquals(type, payload.type());
        return payload;
    }

    static MessagePayload decodeMessage(byte[] bytes) {
        return (MessagePayload) decode(FORMAT, FORMAT.messageType(), bytes);
    }

    static ChunkPayload decodeChunk(byte[] bytes) {
        return (ChunkPayload) decode(FORMAT, FORMAT.chunkType(), bytes);
    }

    static byte[] write(Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        writer.accept(buffer);
        return ByteBufUtil.getBytes(buffer);
    }

    static List<ChunkPayload> chunks(String message, UUID id) throws Exception {
        List<ChunkPayload> chunks = new ArrayList<>();
        FORMAT.split(WireLimits.TO_SERVER, message, WireLimits.MAX_MESSAGE_BYTES, () -> id).forEach(payload -> chunks.add((ChunkPayload) payload));
        return chunks;
    }

    static ChunkPayload firstChunk(UUID id, int messageBytes) {
        return new ChunkPayload(FORMAT.chunkType(), id, messageBytes, 0, ChunkPayload.countChunks(messageBytes), new byte[WireLimits.MAX_CHUNK_DATA_BYTES]);
    }

}
