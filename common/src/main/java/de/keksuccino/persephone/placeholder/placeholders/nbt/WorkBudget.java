package de.keksuccino.persephone.placeholder.placeholders.nbt;

import java.util.concurrent.TimeUnit;

/**
 * Limits how much time the server spends for one player. Counting requests is not enough for that, because one selector for all entities can take longer than a thousand simple requests.
 *
 * <p>Work can't get interrupted, so a single request can use more than what is left. The player then has to wait longer until the next one.</p>
 */
final class WorkBudget {

    /** About 2 milliseconds per tick, which has 50. */
    private static final long NANOS_PER_SECOND = TimeUnit.MILLISECONDS.toNanos(40L);
    private static final long MAX_NANOS = NANOS_PER_SECOND;

    private double availableNanos = MAX_NANOS;
    private long lastNanos;

    WorkBudget(long now) {
        this.lastNanos = now;
    }

    /**
     * @param now In nanoseconds, like all times in here.
     */
    boolean isAvailable(long now) {
        double refill = ((double) (now - this.lastNanos) / TimeUnit.SECONDS.toNanos(1L)) * NANOS_PER_SECOND;
        this.availableNanos = Math.min(MAX_NANOS, this.availableNanos + refill);
        this.lastNanos = now;
        return this.availableNanos > 0.0D;
    }

    void use(long nanos) {
        this.availableNanos -= nanos;
    }

}
