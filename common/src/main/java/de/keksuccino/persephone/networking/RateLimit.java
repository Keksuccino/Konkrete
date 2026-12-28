package de.keksuccino.persephone.networking;

import java.util.concurrent.TimeUnit;

/**
 * Allows short bursts, but only a certain amount per second over a longer time.
 */
final class RateLimit {

    private static final double NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1L);

    private final double burst;
    private final double perSecond;
    private double available;
    private long lastNanos;

    RateLimit(double burst, double perSecond, long nowNanos) {
        this.burst = burst;
        this.perSecond = perSecond;
        this.available = burst;
        this.lastNanos = nowNanos;
    }

    synchronized boolean tryTake(double amount, long nowNanos) {
        double refill = (Math.max(0L, nowNanos - this.lastNanos) / NANOS_PER_SECOND) * this.perSecond;
        this.available = Math.min(this.burst, this.available + refill);
        this.lastNanos = nowNanos;
        if (amount > this.available) return false;
        this.available -= amount;
        return true;
    }

}
