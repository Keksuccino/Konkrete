package de.keksuccino.persephone.networking.wire;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Limits how much memory incomplete messages can use. Everything that gets reserved here also counts for the parent.
 */
@ApiStatus.Internal
public final class ByteBudget {

    private final long limit;
    @Nullable
    private final ByteBudget parent;
    private long used;

    public ByteBudget(long limit, @Nullable ByteBudget parent) {
        this.limit = limit;
        this.parent = parent;
    }

    synchronized boolean tryReserve(long bytes) {
        if ((this.used + bytes) > this.limit) return false;
        if ((this.parent != null) && !this.parent.tryReserve(bytes)) return false;
        this.used += bytes;
        return true;
    }

    synchronized void release(long bytes) {
        this.used -= bytes;
        if (this.parent != null) this.parent.release(bytes);
    }

    synchronized long getUsed() {
        return this.used;
    }

}
