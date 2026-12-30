package de.keksuccino.persephone.media.video.decoder.job;

/**
 * Knows when the pictures of a playing video are needed, see {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder#setPace}. Not thread-safe.
 */
final class DecodingPace {

    private boolean set;
    /** The picture with this timestamp is on screen at {@link #nanos}. */
    private long timestamp;
    private long nanos;
    private double nanosPerUnit;
    private long reserveNanos;
    /** If there was a packet since the pace got set the last time. */
    private boolean hasLastPacket;
    private long lastPacket;

    void set(long timestamp, long now, double nanosPerUnit, long reserveNanos) {
        this.set = true;
        this.timestamp = timestamp;
        this.nanos = now;
        this.nanosPerUnit = nanosPerUnit;
        this.reserveNanos = reserveNanos;
    }

    void clear() {
        this.set = false;
        this.hasLastPacket = false;
    }

    /**
     * If the pictures are needed at a known time. Otherwise, all of them are needed as soon as possible.
     */
    boolean isSet() {
        return this.set;
    }

    double getNanosPerUnit() {
        return this.nanosPerUnit;
    }

    /**
     * How many nanoseconds are left until a picture should be finished. That's earlier than it appears on screen. Any timestamp is allowed, also ones that are far away from the current one, so this can't use long numbers.
     */
    double getTimeLeft(long timestamp, long now) {
        return ((((double) timestamp) - this.timestamp) * this.nanosPerUnit) - this.reserveNanos - (now - this.nanos);
    }

    /**
     * Has to get called for every frame, in decoding order.
     *
     * @return How much longer the video gets with the packet of this frame, or -1 if that isn't known. It's 0 for all frames of a packet except for the first one.
     */
    long addFrame(long timestamp) {
        if (!this.set) return -1L;
        long duration = this.hasLastPacket ? Math.max(0L, timestamp - this.lastPacket) : -1L;
        this.hasLastPacket = true;
        this.lastPacket = timestamp;
        return duration;
    }

}
