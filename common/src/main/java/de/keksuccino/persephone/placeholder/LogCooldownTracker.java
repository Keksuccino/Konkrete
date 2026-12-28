package de.keksuccino.persephone.placeholder;

import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * Limits how often the same message gets logged, for problems that can happen every frame:
 *
 * <pre>{@code
 * private static final LogCooldownTracker LOG_COOLDOWN = new LogCooldownTracker(10_000L, 256, 100_000L);
 *
 * if (LOG_COOLDOWN.tryAcquire(message, System.currentTimeMillis())) LOGGER.error(message);
 * }</pre>
 *
 * <p>Only remembers a limited number of messages, so it never fills the memory. If there are more, the oldest ones can get logged again earlier.
 * Works in all threads, and only one of them gets to log the message.</p>
 */
public final class LogCooldownTracker {

    private static final long ENTRY_OVERHEAD_WEIGHT = 64L;

    private final BoundedConcurrentCache<String, CooldownEntry> cooldowns;
    private final long cooldownMillis;

    /**
     * @param maximumEntries The maximum number of remembered keys.
     * @param maximumWeight The maximum total length of all remembered keys, plus a small overhead per key. A key heavier than this never
     *                      gets remembered, so its message would get logged every time.
     */
    public LogCooldownTracker(long cooldownMillis, int maximumEntries, long maximumWeight) {
        if (cooldownMillis <= 0L) throw new IllegalArgumentException("cooldownMillis must be positive");
        this.cooldownMillis = cooldownMillis;
        this.cooldowns = new BoundedConcurrentCache<>(maximumEntries, maximumWeight, (key, ignored) -> ENTRY_OVERHEAD_WEIGHT + key.length());
    }

    /**
     * @param key Usually the message itself. It must not contain anything that changes every time.
     * @return If the message should get logged now, which starts its cooldown again.
     */
    public boolean tryAcquire(@NotNull String key, long nowMillis) {
        Objects.requireNonNull(key);
        CooldownEntry candidate = new CooldownEntry(nowMillis);
        CooldownEntry result = this.cooldowns.compute(key, (ignored, current) -> ((current == null) || hasElapsed(current.claimedAtMillis(), nowMillis, this.cooldownMillis)) ? candidate : current);
        return result == candidate;
    }

    int size() {
        return this.cooldowns.size();
    }

    private static boolean hasElapsed(long previousMillis, long nowMillis, long cooldownMillis) {
        if (nowMillis < previousMillis) return true;
        long elapsed = nowMillis - previousMillis;
        return (elapsed < 0L) || (elapsed >= cooldownMillis);
    }

    private record CooldownEntry(long claimedAtMillis) {
    }

}
