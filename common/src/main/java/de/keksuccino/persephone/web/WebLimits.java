package de.keksuccino.persephone.web;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.Objects;

/**
 * Limits how long a request can take and how much data the server can send, so a broken or malicious server can't fill the memory or keep threads busy forever. The presets are a good start,
 * everything in them can get changed.
 *
 * <p>If the answer is too big, the request fails with a {@link WebSizeLimitException}. If something takes too long, it fails with a {@link java.net.http.HttpTimeoutException}. A {@link WebRequest}
 * doesn't get tried again after that. Connecting to the server always fails with a normal {@link java.io.IOException} after 10 seconds, no matter how high the limits are.</p>
 *
 * @param responseTimeout How long the server can take to start with its answer. Every redirect and every retry gets this time again. Doesn't include the time it takes to upload the body of the
 * request.
 * @param readTimeout How long the server can stop sending data in the middle of its answer.
 * @param overallTimeout How long everything can take, including redirects, retries and reading the answer. NULL for no limit.
 * @param maxBytes How many bytes the answer can have. This is the size after unpacking it, because small compressed answers can become huge.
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
    /** Music and sounds. 512 MB and 10 minutes. */
    public static final WebLimits AUDIO = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, Duration.ofMinutes(10L), 512L * MEGABYTE);
    /**
     * Videos that play while they load. There are no limits for the size and overall time, because long videos are big, and slow connections are fine. Only a server that doesn't answer or stops
     * sending data for 30 seconds ends the request.
     *
     * <p>The video player stops loading before the drive gets too full. <b>Everything else that saves such a video has to watch the free space of the drive by itself</b>, see
     * {@link de.keksuccino.persephone.file.FileUtils#getUsableSpace}.</p>
     */
    public static final WebLimits VIDEO = new WebLimits(DEFAULT_TIMEOUT, DEFAULT_TIMEOUT, null, Long.MAX_VALUE);
    /**
     * Files that a {@link WebDownload} saves on the drive. There are no limits for the size and overall time, because slow connections are fine. The download only fails if the server doesn't answer
     * or stops sending data for 30 seconds. Set a size with {@link #withMaxBytes(long)} for servers that aren't trusted, because they could fill the drive.
     */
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
