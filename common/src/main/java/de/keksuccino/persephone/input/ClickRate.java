package de.keksuccino.persephone.input;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;

/**
 * Counts how many clicks happened in the last second.
 */
final class ClickRate {

    private static final long WINDOW_NANOS = 1_000_000_000L;

    private final LongArrayFIFOQueue clicks = new LongArrayFIFOQueue();

    synchronized void add(long nowNanos) {
        this.removeOld(nowNanos);
        this.clicks.enqueue(nowNanos);
    }

    synchronized int count(long nowNanos) {
        this.removeOld(nowNanos);
        return this.clicks.size();
    }

    private void removeOld(long nowNanos) {
        while (!this.clicks.isEmpty() && ((nowNanos - this.clicks.firstLong()) >= WINDOW_NANOS)) {
            this.clicks.dequeueLong();
        }
    }

}
