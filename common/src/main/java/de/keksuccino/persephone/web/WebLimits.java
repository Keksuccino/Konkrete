package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.Objects;

/**
 * Stops requests that take too long or send too much data, so a broken or malicious server can't fill the memory or keep threads busy forever.
 * The presets are a good start, everything in them can get changed.
 *
 * @param responseTimeout How long the server can take to answer. Doesn't include the time it takes to upload the body of the request.
 * @param readTimeout How long the server can stop sending data in the middle of its answer.
 * @param overallTimeout How long everything can take, including retries and reading the answer. NULL for no limit.
 * @param maxBytes How big the answer can get. This is the size after unpacking it, because small compressed answers can become huge.
 */
public record WebLimits(@NotNull Duration responseTimeout, @NotNull Duration readTimeout, @Nullable Duration overallTimeout, long maxBytes) {

    private static final long MEGABYTE = 1024L * 1024L;
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30L);

    /** Everything that has no better preset. 256 MB and 5 minutes. */
    public static final WebLimits GENERAL = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, Duration.ofMinutes(5L), 256L * MEGABYTE);
    /** Text, JSON and answers of APIs. 8 MB and 1 minute. */
    public static final WebLimits TEXT = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, Duration.ofMinutes(1L), 8L * MEGABYTE);
    /** Images that get loaded into the memory. 128 MB and 3 minutes. */
    public static final WebLimits IMAGE = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, Duration.ofMinutes(3L), 128L * MEGABYTE);
    /** 512 MB and 10 minutes. */
    public static final WebLimits AUDIO = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, Duration.ofMinutes(10L), 512L * MEGABYTE);
    /**
     * Videos that play while they load. No limits for the size and overall time, because long videos are big, and slow connections are fine as long as they don't stall.
     * The video player stops loading before the drive gets too full. Everything else that saves such a video has to take care of that on its own, see {@link de.keksuccino.persephone.file.FileUtils#getUsableSpace}.
     */
    public static final WebLimits VIDEO = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, null, Long.MAX_VALUE);
    /** Downloads that go to the drive. No limits for the size and overall time, because slow connections are fine as long as they don't stall. */
    public static final WebLimits DOWNLOAD = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, null, Long.MAX_VALUE);
    /** Quick checks that only need the headers of the answer. 1 MB and 10 seconds. */
    public static final WebLimits CHECK = new WebLimits(Duration.ofSeconds(5L), Duration.ofSeconds(5L), Duration.ofSeconds(10L), MEGABYTE);

    public WebLimits {
        requirePositive(responseTimeout);
        requirePositive(readTimeout);
        if (overallTimeout != null) requirePositive(overallTimeout);
        if (maxBytes < 0L) throw new IllegalArgumentException("The maximum size can't be negative");
    }

    @NotNull
    public WebLimits withResponseTimeout(@NotNull Duration responseTimeout) {
        return new WebLimits(responseTimeout, this.readTimeout, this.overallTimeout, this.maxBytes);
    }

    @NotNull
    public WebLimits withReadTimeout(@NotNull Duration readTimeout) {
        return new WebLimits(this.responseTimeout, readTimeout, this.overallTimeout, this.maxBytes);
    }

    @NotNull
    public WebLimits withOverallTimeout(@Nullable Duration overallTimeout) {
        return new WebLimits(this.responseTimeout, this.readTimeout, overallTimeout, this.maxBytes);
    }

    @NotNull
    public WebLimits withMaxBytes(long maxBytes) {
        return new WebLimits(this.responseTimeout, this.readTimeout, this.overallTimeout, maxBytes);
    }

    private static void requirePositive(@NotNull Duration duration) {
        if (!Objects.requireNonNull(duration).isPositive()) throw new IllegalArgumentException("Timeouts have to be longer than 0");
    }

}
