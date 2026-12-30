package de.keksuccino.persephone.media.video.player.loop;

import java.util.concurrent.atomic.AtomicLong;

/**
 * How much memory the recordings of all videos can use together. Whoever comes first gets it, so a video that already plays from its recording never loses its memory to another one. All methods work on any thread.
 */
public final class LoopMemory {

    /**
     * 64 MB if the game can use 2 GB. That's about what the decoder of a single 1080p video needs together with its waiting pictures, and a video with a complete recording doesn't have a decoder anymore.
     */
    private static final long HEAP_SHARE = 32L;
    /** The budget of all video players. */
    public static final LoopMemory SHARED = new LoopMemory(Runtime.getRuntime().maxMemory() / HEAP_SHARE);

    private final long limit;
    private final AtomicLong used = new AtomicLong();

    /**
     * Creates a budget of its own, for tests. Everything else uses {@link #SHARED}.
     *
     * @param limit In bytes. With 0, nothing ever gets recorded.
     */
    public LoopMemory(long limit) {
        this.limit = limit;
    }

    /**
     * Has to get called before memory gets allocated.
     *
     * @return False if there isn't enough left. Nothing got reserved then.
     */
    boolean reserve(long bytes) {
        while (true) {
            long used = this.used.get();
            if ((used + bytes) > this.limit) return false;
            if (this.used.compareAndSet(used, used + bytes)) return true;
        }
    }

    /**
     * Gives back what got reserved before.
     */
    void free(long bytes) {
        this.used.addAndGet(-bytes);
    }

    /**
     * How many bytes there are for all videos together.
     */
    long getLimit() {
        return this.limit;
    }

    /**
     * How many bytes nobody uses at the moment.
     */
    long getAvailable() {
        return this.limit - this.used.get();
    }

    /**
     * How many bytes all recordings use at the moment.
     */
    public long getUsed() {
        return this.used.get();
    }

}
