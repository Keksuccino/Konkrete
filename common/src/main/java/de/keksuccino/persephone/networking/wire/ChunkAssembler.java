package de.keksuccino.persephone.networking.wire;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.CharacterCodingException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.IntPredicate;
import java.util.function.LongSupplier;

/**
 * Puts the parts of large messages from one channel of one connection together again.
 *
 * <p>The size of the whole message gets reserved as soon as its first part arrives. Otherwise, the other side could start many large messages without finishing them, and send the rest of all of them
 * at once.</p>
 */
@ApiStatus.Internal
public final class ChunkAssembler {

    static final int MAX_INCOMPLETE_MESSAGES = 4;
    static final long TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(30L);
    private static final int MAX_ENDED_IDS = 256;

    private final IntPredicate sizeCheck;
    private final ByteBudget budget;
    private final LongSupplier clock;
    private final Map<UUID, IncompleteMessage> messages = new HashMap<>();
    /** Messages that are complete or got rejected, the oldest one first. Needed because the rest of their parts can still arrive, which would look like new messages that never get complete. */
    private final LinkedHashSet<UUID> endedIds = new LinkedHashSet<>();
    private boolean closed;

    /**
     * @param sizeCheck Gets asked once for every new message, with its whole size in bytes. The message gets ignored if it returns FALSE, before anything has to do work for it.
     * @param clock The current time in nanoseconds.
     */
    public ChunkAssembler(@NotNull IntPredicate sizeCheck, @NotNull ByteBudget budget, @NotNull LongSupplier clock) {
        this.sizeCheck = sizeCheck;
        this.budget = budget;
        this.clock = clock;
    }

    /**
     * @return The message if this was its last missing part, otherwise NULL. Broken messages and messages that are over the limits get ignored.
     */
    @Nullable
    public synchronized String accept(@NotNull ChunkPayload chunk) {
        UUID id = chunk.messageId();
        if (this.closed || (id == null)) return null;
        this.removeStaleMessages();
        if (this.endedIds.contains(id)) return null;
        byte[] data = chunk.data();
        if (data == null) {
            this.end(id);
            return null;
        }
        IncompleteMessage message = this.messages.get(id);
        if (message == null) {
            if ((this.messages.size() >= MAX_INCOMPLETE_MESSAGES) || !this.sizeCheck.test(chunk.messageBytes()) || !this.budget.tryReserve(chunk.messageBytes())) {
                this.end(id);
                return null;
            }
            message = new IncompleteMessage(chunk.messageBytes(), chunk.count());
            this.messages.put(id, message);
        }
        if ((message.bytes != chunk.messageBytes()) || (message.parts[chunk.index()] != null)) {
            this.end(id);
            return null;
        }
        message.parts[chunk.index()] = data;
        message.missingParts--;
        message.lastPartNanos = this.clock.getAsLong();
        if (message.missingParts > 0) return null;
        this.end(id);
        try {
            return message.join();
        } catch (CharacterCodingException ex) {
            return null;
        }
    }

    /**
     * Frees the memory of messages that didn't get a new part for 30 seconds.
     */
    public synchronized void removeStaleMessages() {
        if (this.messages.isEmpty()) return;
        long now = this.clock.getAsLong();
        Iterator<Map.Entry<UUID, IncompleteMessage>> iterator = this.messages.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, IncompleteMessage> entry = iterator.next();
            if ((now - entry.getValue().lastPartNanos) < TIMEOUT_NANOS) continue;
            iterator.remove();
            this.budget.release(entry.getValue().bytes);
            this.addEndedId(entry.getKey());
        }
    }

    /**
     * Frees all memory and ignores everything that arrives after that.
     */
    public synchronized void close() {
        this.closed = true;
        this.messages.values().forEach(message -> this.budget.release(message.bytes));
        this.messages.clear();
        this.endedIds.clear();
    }

    private void end(@NotNull UUID id) {
        IncompleteMessage message = this.messages.remove(id);
        if (message != null) this.budget.release(message.bytes);
        this.addEndedId(id);
    }

    private void addEndedId(@NotNull UUID id) {
        if (this.endedIds.size() >= MAX_ENDED_IDS) this.endedIds.removeFirst();
        this.endedIds.add(id);
    }

    private static final class IncompleteMessage {

        private final int bytes;
        private final byte[][] parts;
        private int missingParts;
        private long lastPartNanos;

        private IncompleteMessage(int bytes, int parts) {
            this.bytes = bytes;
            this.parts = new byte[parts][];
            this.missingParts = parts;
        }

        /**
         * Only works with all parts together, because characters can start in one part and end in the next one.
         */
        @NotNull
        private String join() throws CharacterCodingException {
            byte[] joined = new byte[this.bytes];
            int position = 0;
            for (byte[] part : this.parts) {
                System.arraycopy(part, 0, joined, position, part.length);
                position += part.length;
            }
            return StrictUtf8.decode(joined);
        }

    }

}
