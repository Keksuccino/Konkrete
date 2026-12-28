package de.keksuccino.persephone.networking.wire;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class ChunkAssemblerTest {

    private static final int SMALLEST = WireLimits.MAX_SINGLE_MESSAGE_BYTES + 1;

    private final AtomicLong clock = new AtomicLong(Long.MAX_VALUE - 5L);
    private final ByteBudget budget = new ByteBudget(16L * 1024L * 1024L, null);
    private final ChunkAssembler assembler = this.createAssembler();

    @Test
    void messagesAreCompleteWithTheirLastPart() throws Exception {
        String message = "a".repeat(WireLimits.MAX_CHUNK_DATA_BYTES * 2) + "end";
        List<ChunkPayload> chunks = WireTestSupport.chunks(message, UUID.randomUUID());

        assertNull(this.assembler.accept(chunks.get(0)));
        assertEquals(message.length(), this.budget.getUsed());
        assertNull(this.assembler.accept(chunks.get(1)));
        assertEquals(message, this.assembler.accept(chunks.get(2)));
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void partsCanArriveInAnyOrderAndSplitCharacters() throws Exception {
        String message = "a".repeat(WireLimits.MAX_CHUNK_DATA_BYTES - 1) + "😀" + "ü".repeat(WireLimits.MAX_CHUNK_DATA_BYTES);
        String result = null;
        for (ChunkPayload chunk : WireTestSupport.chunks(message, UUID.randomUUID()).reversed()) {
            assertNull(result);
            result = this.assembler.accept(chunk);
        }
        assertEquals(message, result);
    }

    @Test
    void partsOfEndedMessagesNeverStartNewOnes() throws Exception {
        List<ChunkPayload> chunks = WireTestSupport.chunks("x".repeat(SMALLEST), UUID.randomUUID());
        this.assembler.accept(chunks.get(0));
        assertNotNull(this.assembler.accept(chunks.get(1)));

        assertNull(this.assembler.accept(chunks.get(0)));
        assertNull(this.assembler.accept(chunks.get(1)));
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void contradictingPartsEndTheMessage() throws Exception {
        List<ChunkPayload> duplicate = WireTestSupport.chunks("x".repeat(SMALLEST), UUID.randomUUID());
        this.assembler.accept(duplicate.get(0));
        this.assembler.accept(duplicate.get(0));
        assertEquals(0L, this.budget.getUsed());
        assertNull(this.assembler.accept(duplicate.get(1)));

        UUID otherSize = UUID.randomUUID();
        this.assembler.accept(WireTestSupport.firstChunk(otherSize, SMALLEST));
        this.assembler.accept(WireTestSupport.chunks("x".repeat(SMALLEST + 1), otherSize).get(1));
        assertEquals(0L, this.budget.getUsed());

        UUID invalid = UUID.randomUUID();
        this.assembler.accept(WireTestSupport.firstChunk(invalid, SMALLEST));
        this.assembler.accept(new ChunkPayload(WireTestSupport.FORMAT.chunkType(), invalid, 0, 0, 0, null));
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void brokenTextGetsIgnored() {
        UUID id = UUID.randomUUID();
        this.assembler.accept(WireTestSupport.firstChunk(id, SMALLEST));
        assertNull(this.assembler.accept(new ChunkPayload(WireTestSupport.FORMAT.chunkType(), id, SMALLEST, 1, 2, new byte[]{(byte) 0xC3})));
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void messagesTimeOutAfterTheirLastPart() throws Exception {
        List<ChunkPayload> chunks = WireTestSupport.chunks("x".repeat(WireLimits.MAX_CHUNK_DATA_BYTES * 2 + 1), UUID.randomUUID());
        this.assembler.accept(chunks.get(0));
        this.clock.addAndGet(ChunkAssembler.TIMEOUT_NANOS - 1L);
        this.assembler.accept(chunks.get(1));
        this.clock.addAndGet(ChunkAssembler.TIMEOUT_NANOS - 1L);
        this.assembler.removeStaleMessages();
        assertTrue(this.budget.getUsed() > 0L);

        this.clock.incrementAndGet();
        this.assembler.removeStaleMessages();
        assertEquals(0L, this.budget.getUsed());
        assertNull(this.assembler.accept(chunks.get(2)));
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void onlySomeMessagesCanBeIncompleteAtTheSameTime() {
        for (int i = 0; i < (ChunkAssembler.MAX_INCOMPLETE_MESSAGES + 3); i++) {
            this.assembler.accept(WireTestSupport.firstChunk(UUID.randomUUID(), SMALLEST));
        }
        assertEquals((long) SMALLEST * ChunkAssembler.MAX_INCOMPLETE_MESSAGES, this.budget.getUsed());
    }

    @Test
    void theWholeSizeGetsReservedWithTheFirstPart() throws Exception {
        UUID id = UUID.randomUUID();
        this.assembler.accept(WireTestSupport.firstChunk(id, WireLimits.MAX_MESSAGE_BYTES));
        this.assembler.accept(WireTestSupport.firstChunk(UUID.randomUUID(), WireLimits.MAX_MESSAGE_BYTES));
        assertEquals(16L * 1024L * 1024L, this.budget.getUsed());

        List<ChunkPayload> rejected = WireTestSupport.chunks("x".repeat(SMALLEST), UUID.randomUUID());
        this.assembler.accept(rejected.get(0));
        // Frees the memory of the first message by breaking it
        this.assembler.accept(WireTestSupport.firstChunk(id, WireLimits.MAX_MESSAGE_BYTES));
        assertNull(this.assembler.accept(rejected.get(1)));
        assertEquals(WireLimits.MAX_MESSAGE_BYTES, this.budget.getUsed());
    }

    @Test
    void parentBudgetLimitsAllConnectionsTogether() {
        ByteBudget shared = new ByteBudget(SMALLEST * 3L, null);
        ByteBudget first = new ByteBudget(SMALLEST * 2L, shared);
        ByteBudget second = new ByteBudget(SMALLEST * 2L, shared);
        assertTrue(first.tryReserve(SMALLEST * 2L));
        assertFalse(first.tryReserve(1L));
        assertFalse(second.tryReserve(SMALLEST * 2L));
        assertTrue(second.tryReserve(SMALLEST));
        first.release(SMALLEST * 2L);
        assertEquals(SMALLEST, shared.getUsed());
    }

    @Test
    void messagesThatFailTheSizeCheckGetIgnored() throws Exception {
        ChunkAssembler strict = new ChunkAssembler(bytes -> bytes <= SMALLEST, this.budget, this.clock::get);
        for (ChunkPayload chunk : WireTestSupport.chunks("x".repeat(SMALLEST + 1), UUID.randomUUID())) {
            assertNull(strict.accept(chunk));
            assertEquals(0L, this.budget.getUsed());
        }
        String result = null;
        for (ChunkPayload chunk : WireTestSupport.chunks("x".repeat(SMALLEST), UUID.randomUUID())) result = strict.accept(chunk);
        assertNotNull(result);
    }

    @Test
    void closingFreesEverythingForever() {
        this.assembler.accept(WireTestSupport.firstChunk(UUID.randomUUID(), SMALLEST));
        this.assembler.close();
        assertEquals(0L, this.budget.getUsed());
        this.assembler.accept(WireTestSupport.firstChunk(UUID.randomUUID(), SMALLEST));
        this.assembler.close();
        assertEquals(0L, this.budget.getUsed());
    }

    @Test
    void partsFromManyThreadsCompleteTheMessageOnce() throws Exception {
        String message = "x".repeat(WireLimits.MAX_CHUNK_DATA_BYTES * 7);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (ChunkPayload chunk : WireTestSupport.chunks(message, UUID.randomUUID())) {
                results.add(executor.submit(() -> {
                    start.await();
                    return this.assembler.accept(chunk);
                }));
            }
            start.countDown();
            int completed = 0;
            for (Future<String> result : results) {
                if (message.equals(result.get())) completed++;
            }
            assertEquals(1, completed);
        }
        assertEquals(0L, this.budget.getUsed());
    }

    private ChunkAssembler createAssembler() {
        return new ChunkAssembler(bytes -> true, this.budget, this.clock::get);
    }

}
