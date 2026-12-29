package de.keksuccino.persephone.networking.wire;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.Test;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;

class PayloadFormatTest {

    private static final UUID ID = new UUID(0x0102030405060708L, 0x1112131415161718L);
    /** Minecraft doesn't accept more than this from clients. */
    private static final int MAX_SERVERBOUND_BYTES = 32767;

    /**
     * Other versions of mods read exactly these bytes, so if this test fails, the change breaks the connection to all of them.
     */
    @Test
    void messagesHaveFixedBytes() throws Exception {
        assertEquals("067365727665720b7365743a7b2261223a317d", HexFormat.of().formatHex(encodeSingle(WireLimits.TO_SERVER, "set:{\"a\":1}")));
        assertEquals("06636c69656e7408783af09f9880c3bc", HexFormat.of().formatHex(encodeSingle(WireLimits.TO_CLIENT, "x:😀ü")));
    }

    @Test
    void idsOnlyDependOnTheMod() {
        assertEquals("test:packet", WireTestSupport.FORMAT.messageType().id().toString());
        assertEquals("test:packet_chunk", WireTestSupport.FORMAT.chunkType().id().toString());
    }

    @Test
    void chunksHaveFixedBytes() throws Exception {
        List<ChunkPayload> chunks = WireTestSupport.chunks("ab".repeat(15361), ID);
        assertEquals(2, chunks.size());

        byte[] first = WireTestSupport.encode(WireTestSupport.FORMAT, chunks.getFirst());
        byte[] second = WireTestSupport.encode(WireTestSupport.FORMAT, chunks.getLast());
        assertEquals(ChunkPayload.HEADER_BYTES + WireLimits.MAX_CHUNK_DATA_BYTES, first.length);
        assertEquals("0101020304050607081112131415161718000078020000000000000002000078006162", HexFormat.of().formatHex(Arrays.copyOf(first, ChunkPayload.HEADER_BYTES + 2)));
        assertEquals("0101020304050607081112131415161718000078020000000100000002000000026162", HexFormat.of().formatHex(second));
    }

    @Test
    void sizeInBytesDecidesAboutTheFormat() throws Exception {
        for (String character : List.of("x", "ü", "€", "😀")) {
            int characterBytes = character.getBytes(StandardCharsets.UTF_8).length;
            String largestSingle = character.repeat(WireLimits.MAX_SINGLE_MESSAGE_BYTES / characterBytes);
            byte[] bytes = encodeSingle(WireLimits.TO_SERVER, largestSingle);
            assertTrue(bytes.length <= MAX_SERVERBOUND_BYTES);
            assertEquals(largestSingle, WireTestSupport.decodeMessage(bytes).message());

            List<CustomPacketPayload> chunks = split(largestSingle + "x", WireLimits.MAX_MESSAGE_BYTES);
            assertEquals(2, chunks.size());
            for (CustomPacketPayload chunk : chunks) {
                assertInstanceOf(ChunkPayload.class, chunk);
                assertTrue(WireTestSupport.encode(WireTestSupport.FORMAT, chunk).length <= MAX_SERVERBOUND_BYTES);
            }
        }
    }

    @Test
    void messagesOverTheLimitDontGetSplit() throws Exception {
        assertNotNull(split("x".repeat(WireLimits.MAX_MESSAGE_BYTES), WireLimits.MAX_MESSAGE_BYTES));
        assertNull(split("x".repeat(WireLimits.MAX_MESSAGE_BYTES + 1), WireLimits.MAX_MESSAGE_BYTES));
        assertNotNull(split("€".repeat(20_000), 60_000));
        assertNull(split("€".repeat(20_000), 59_999));
    }

    @Test
    void halfCharactersCantGetSent() {
        for (String broken : List.of("x\uD83D", "\uDE00x", "\uD83D\uD83D\uDE00")) {
            assertThrows(CharacterCodingException.class, () -> split(broken, WireLimits.MAX_MESSAGE_BYTES));
        }
    }

    @Test
    void everyLargeMessageGetsItsOwnId() throws Exception {
        String message = "x".repeat(WireLimits.MAX_SINGLE_MESSAGE_BYTES + 1);
        ChunkPayload first = (ChunkPayload) split(message, WireLimits.MAX_MESSAGE_BYTES).getFirst();
        ChunkPayload second = (ChunkPayload) split(message, WireLimits.MAX_MESSAGE_BYTES).getFirst();
        assertNotEquals(first.messageId(), second.messageId());
    }

    @Test
    void brokenMessagesGetReadCompletelyWithoutFailing() throws Exception {
        byte[] valid = encodeSingle(WireLimits.TO_SERVER, "set:{}");
        assertInvalidMessage(new byte[0]);
        assertInvalidMessage(Arrays.copyOf(valid, valid.length - 1));
        assertInvalidMessage(Arrays.copyOf(valid, valid.length + 1));
        assertInvalidMessage(new byte[MAX_SERVERBOUND_BYTES]);
        // Never ending VarInt
        assertInvalidMessage(new byte[]{-1, -1, -1, -1, -1, -1});
        // Negative length
        assertInvalidMessage(WireTestSupport.write(buffer -> buffer.writeUtf("server").writeVarInt(-1)));
        // Longer than the payload, and longer than allowed
        assertInvalidMessage(WireTestSupport.write(buffer -> buffer.writeUtf("server").writeVarInt(1000).writeByte('x')));
        assertInvalidMessage(WireTestSupport.write(buffer -> buffer.writeUtf("server").writeUtf("x".repeat(WireLimits.MAX_SINGLE_MESSAGE_BYTES + 1), 50_000)));
        assertInvalidMessage(WireTestSupport.write(buffer -> buffer.writeUtf("x".repeat(33)).writeUtf("set:{}")));
        // Broken UTF-8
        assertInvalidMessage(WireTestSupport.write(buffer -> buffer.writeUtf("server").writeVarInt(2).writeBytes(new byte[]{(byte) 0xC3, 0x28})));
    }

    @Test
    void replacementCharacterIsValidText() throws Exception {
        assertEquals("x:\uFFFD", WireTestSupport.decodeMessage(encodeSingle(WireLimits.TO_SERVER, "x:\uFFFD")).message());
    }

    @Test
    void brokenChunksGetReadCompletelyWithoutFailing() {
        int size = WireLimits.MAX_CHUNK_DATA_BYTES;
        assertValidChunk(true, 1, size + 5, 1, 2, 5, 5);
        // Version, count, index and all sizes have to fit together
        assertValidChunk(false, 2, size + 5, 1, 2, 5, 5);
        assertValidChunk(false, 1, size + 5, 1, 3, 5, 5);
        assertValidChunk(false, 1, size + 5, 2, 2, 5, 5);
        assertValidChunk(false, 1, size + 5, -1, 2, 5, 5);
        assertValidChunk(false, 1, size + 5, 0, 2, 5, 5);
        assertValidChunk(false, 1, size + 6, 1, 2, 5, 5);
        assertValidChunk(false, 1, size + 5, 1, 2, 5, 4);
        assertValidChunk(false, 1, size + 5, 1, 2, 5, 6);
        // Must not allocate the size that the other side claims
        assertValidChunk(false, 1, size + 5, 1, 2, Integer.MAX_VALUE, 5);
        assertValidChunk(false, 1, Integer.MAX_VALUE, 0, 69906, size, size);
        assertValidChunk(false, 1, WireLimits.MAX_MESSAGE_BYTES + 1, 0, 274, size, size);
        // Small enough for a normal message
        assertValidChunk(false, 1, size, 0, 1, size, size);
        assertValidChunk(false, 1, -1, 0, 0, 0, 0);

        assertNull(WireTestSupport.decodeChunk(new byte[ChunkPayload.HEADER_BYTES - 1]).data());
        assertNull(WireTestSupport.decodeChunk(new byte[0]).data());
    }

    private static void assertValidChunk(boolean valid, int version, int messageBytes, int index, int count, int claimedDataBytes, int dataBytes) {
        Consumer<FriendlyByteBuf> writer = buffer -> {
            buffer.writeByte(version);
            buffer.writeUUID(ID);
            buffer.writeInt(messageBytes).writeInt(index).writeInt(count).writeInt(claimedDataBytes).writeBytes(new byte[dataBytes]);
        };
        ChunkPayload chunk = WireTestSupport.decodeChunk(WireTestSupport.write(writer));
        assertEquals(valid, chunk.data() != null);
        assertEquals(ID, chunk.messageId());
    }

    private static void assertInvalidMessage(byte[] bytes) {
        assertNull(WireTestSupport.decodeMessage(bytes).message());
    }

    private static byte[] encodeSingle(String direction, String message) throws Exception {
        List<CustomPacketPayload> payloads = WireTestSupport.FORMAT.split(direction, message, WireLimits.MAX_MESSAGE_BYTES);
        assertEquals(1, payloads.size());
        return WireTestSupport.encode(WireTestSupport.FORMAT, payloads.getFirst());
    }

    private static List<CustomPacketPayload> split(String message, int maxBytes) throws CharacterCodingException {
        return WireTestSupport.FORMAT.split(WireLimits.TO_SERVER, message, maxBytes);
    }

}
