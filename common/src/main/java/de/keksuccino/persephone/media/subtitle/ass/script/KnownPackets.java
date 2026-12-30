package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;

/**
 * Remembers which packets of a video file were added already. After a seek, the same ones come again.
 */
public final class KnownPackets {

    /** Numbers above this one don't count, because they would need too much memory. */
    private static final int MAX_READ_ORDER = 10 * 1024 * 1024 * 8;

    private final BitSet readOrders = new BitSet();
    /** Hashes of the packets without a usable number. */
    private final Set<Long> hashes = new HashSet<>();

    static boolean isUsable(int readOrder) {
        return (readOrder >= 0) && (readOrder < MAX_READ_ORDER);
    }

    /**
     * @param readOrder The number of the packet, which has to be {@link #isUsable}.
     * @return False if it was there before.
     */
    boolean add(int readOrder) {
        if (this.readOrders.get(readOrder)) return false;
        this.readOrders.set(readOrder);
        return true;
    }

    /**
     * For packets without a number. Two packets are the same if their times and their data are the same.
     *
     * @return False if it was there before.
     */
    public boolean add(long time, long duration, byte @NotNull [] data, int offset, int size) {
        long hash = mix(mix(size, time), duration);
        for (int i = offset; i < (offset + size); i++) hash = mix(hash, data[i]);
        return this.hashes.add(hash);
    }

    /**
     * One step of a 64-bit hash that spreads every bit of the value over all bits of the result.
     */
    private static long mix(long hash, long value) {
        hash = (hash ^ value) * 0x9E3779B97F4A7C15L;
        return hash ^ (hash >>> 32);
    }

}
