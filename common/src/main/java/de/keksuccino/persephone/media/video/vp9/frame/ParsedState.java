package de.keksuccino.persephone.media.video.vp9.frame;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Something that later frames need from a frame for their own parsing: probabilities, motion vectors or segment ids. It's independent of the pixels, so it never keeps the memory of a frame
 * alive.<br><br>
 *
 * The frame that the object belongs to fills it on a worker thread, while later frames already hold it. They only start parsing when it's {@link #isPending() not pending} anymore. Everybody who
 * holds the object owns a reference to it. After the last {@link #release()}, it goes back to its {@link StatePool}.
 */
@ApiStatus.Internal
public abstract class ParsedState {

    private static final int PENDING = 0;
    private static final int READY = 1;
    private static final int FAILED = 2;

    @Nullable
    private final StatePool<?> pool;
    private final AtomicInteger references = new AtomicInteger();
    /** Gets written after the content, so reading it makes the content visible to the reading thread. */
    private volatile int state;

    /**
     * @param pool NULL for constant objects that are always ready and don't get reused.
     */
    protected ParsedState(@Nullable StatePool<?> pool) {
        this.pool = pool;
        this.state = (pool == null) ? READY : PENDING;
    }

    /**
     * Gets called when the object leaves the pool. The caller of the pool owns the first reference.
     */
    final void start() {
        this.state = PENDING;
        this.references.set(1);
    }

    /**
     * If the frame that fills the object didn't get that far yet.
     */
    public final boolean isPending() {
        return this.state == PENDING;
    }

    /**
     * If the content will never be there, because decoding the frame failed.
     */
    public final boolean isFailed() {
        return this.state == FAILED;
    }

    /**
     * Publishes the content. It must not change anymore afterwards.
     */
    public final void finish() {
        this.state = READY;
    }

    /**
     * Has to get called when the frame is over, no matter how. Without {@link #finish()} before, the content counts as failed.
     */
    public final void end() {
        if (this.state == PENDING) this.state = FAILED;
    }

    public final void retain() {
        if (this.pool != null) this.references.incrementAndGet();
    }

    public final void release() {
        if (this.pool == null) return;
        int left = this.references.decrementAndGet();
        if (left == 0) {
            this.pool.recycle(this);
        } else if (left < 0) {
            throw new IllegalStateException("State got released too often");
        }
    }

    /**
     * Puts another object into a variable, like {@code this.x = ParsedState.replace(this.x, next)}. Retains the new object and releases the old one. Both can be NULL, or the same object.<br><br>
     *
     * The first variable for an object from {@link StatePool#acquire()} has to be set without this method, because the object already has the reference for it. With another one, it would never go back
     * to the pool.
     *
     * @return The new object. It has to get stored in the variable.
     */
    @Nullable
    public static <T extends ParsedState> T replace(@Nullable T previous, @Nullable T next) {
        // This order also works if both are the same
        if (next != null) next.retain();
        if (previous != null) previous.release();
        return next;
    }

    /**
     * Creates an object for a pool, normally just a constructor.
     */
    @FunctionalInterface
    public interface Factory<T extends ParsedState> {

        @NotNull
        T create(@NotNull StatePool<T> pool);

    }

}
