package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Decides how often and how fast something gets tried again after a temporary failure. The delay doubles every time.
 *
 * @param maxRetries How often to try it again after the first try.
 * @param firstDelay The delay before the first retry.
 * @param maxDelay The longest possible delay. If a server asks for a longer one, the request doesn't get tried again.
 */
public record WebRetry(int maxRetries, @NotNull Duration firstDelay, @NotNull Duration maxDelay) {

    public static final WebRetry NONE = new WebRetry(0, Duration.ZERO, Duration.ZERO);
    /** Two retries after about half a second and one second. */
    public static final WebRetry DEFAULT = new WebRetry(2, Duration.ofMillis(500L), Duration.ofSeconds(10L));
    /** Five retries within about half a minute, so big downloads survive short problems with the internet connection. */
    public static final WebRetry DOWNLOAD = new WebRetry(5, Duration.ofSeconds(1L), Duration.ofSeconds(30L));

    /** Delays get up to this much shorter, so clients that failed at the same moment don't all come back at the same moment. */
    private static final double MAX_JITTER = 0.25D;
    private static final int MAX_DOUBLINGS = 30;

    public WebRetry {
        if (maxRetries < 0) throw new IllegalArgumentException("The number of retries can't be negative");
        if (firstDelay.isNegative() || maxDelay.isNegative()) throw new IllegalArgumentException("Delays can't be negative");
    }

    /**
     * @param retries How often it got tried again already.
     * @param requestedDelay The delay the server asked for, or NULL if it didn't.
     * @return How long to wait before trying it again, or NULL to give up.
     */
    @Nullable
    public Duration getDelay(int retries, @Nullable Duration requestedDelay) {
        if (retries >= this.maxRetries) return null;
        if (requestedDelay != null) return (requestedDelay.compareTo(this.maxDelay) <= 0) ? requestedDelay : null;
        double delay = Math.min(this.maxDelay.toMillis(), this.firstDelay.toMillis() * (double) (1L << Math.min(retries, MAX_DOUBLINGS)));
        return Duration.ofMillis((long) (delay * (1.0D - ThreadLocalRandom.current().nextDouble(MAX_JITTER))));
    }

}
