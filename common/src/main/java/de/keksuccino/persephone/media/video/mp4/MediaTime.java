package de.keksuccino.persephone.media.video.mp4;

/**
 * Converts between nanoseconds and the ticks of a track or movie. Every one of them has its own number of ticks per second, the time scale.
 */
final class MediaTime {

    static final long NANOS_PER_SECOND = 1_000_000_000L;
    /** About 36 years. Larger times only exist in broken files. The limit makes calculations with times safe from overflows, for all possible time scales. */
    static final long MAX_NANOS = 1L << 60;

    private MediaTime() {
    }

    /**
     * Rounds down.
     */
    static long toNanos(long ticks, long timeScale) {
        long seconds = Math.floorDiv(ticks, timeScale);
        if (seconds >= MAX_NANOS / NANOS_PER_SECOND) return MAX_NANOS;
        if (seconds <= -MAX_NANOS / NANOS_PER_SECOND) return -MAX_NANOS;
        return seconds * NANOS_PER_SECOND + (ticks - seconds * timeScale) * NANOS_PER_SECOND / timeScale;
    }

    /**
     * Returns the last tick whose time in nanoseconds isn't larger than the given one. So looking for a time that comes from {@link #toNanos(long, long)} always finds the same tick again.
     */
    static long toTicks(long nanos, long timeScale) {
        if (nanos >= MAX_NANOS) return Long.MAX_VALUE;
        if (nanos <= -MAX_NANOS) return Long.MIN_VALUE;
        long end = nanos + 1;
        long seconds = Math.floorDiv(end, NANOS_PER_SECOND);
        return seconds * timeScale + Math.floorDiv((end - seconds * NANOS_PER_SECOND) * timeScale - 1, NANOS_PER_SECOND);
    }

}
