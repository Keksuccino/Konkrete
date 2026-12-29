package de.keksuccino.persephone.placeholder.placeholders;

import de.keksuccino.persephone.file.FileSnapshot;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.placeholder.FreshValuesScope;
import de.keksuccino.persephone.placeholder.LogCooldownTracker;
import de.keksuccino.persephone.threading.RefreshingCache;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;

/**
 * Keeps what placeholders need from files, so they can ask for it in every frame. Files get read in the background and checked for changes every second while someone uses them.
 *
 * <pre>{@code
 * private static final PlaceholderFileCache<Integer> LINE_COUNTS = new PlaceholderFileCache<>("MyMod-LineCounts", PlaceholderFiles::resolve, file -> FileUtils.readLines(file).size(), 0);
 *
 * // NULL while the file gets read for the first time
 * Integer lineCount = LINE_COUNTS.get("/config/mymod/notes.txt");
 * }</pre>
 */
public final class PlaceholderFileCache<V> {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(1L);
    private static final LogCooldownTracker FAILURE_LOG_COOLDOWN = new LogCooldownTracker(60_000L, 256, 262_144L);
    /** Some file systems only store modification times every 2 seconds, so a file that just got changed can change again without anyone noticing it. */
    private static final long MIN_RELIABLE_AGE_MILLIS = 3000L;

    private final PathResolver pathResolver;
    private final Reader<V> reader;
    private final V missingValue;
    private final RefreshingCache<String, Content<V>> contents;

    /**
     * @param threadName The name of the background threads.
     * @param pathResolver One of the methods of {@link PlaceholderFiles}.
     * @param missingValue Gets returned for files that don't exist, for directories, and for files that placeholders can't read.
     */
    public PlaceholderFileCache(@NotNull String threadName, @NotNull PathResolver pathResolver, @NotNull Reader<V> reader, @NotNull V missingValue) {
        this.pathResolver = Objects.requireNonNull(pathResolver);
        this.reader = Objects.requireNonNull(reader);
        this.missingValue = Objects.requireNonNull(missingValue);
        this.contents = RefreshingCache.<String, Content<V>>builder(threadName, this::load).refreshAfter(REFRESH_INTERVAL).retryAfter(REFRESH_INTERVAL).onFailure(PlaceholderFileCache::logFailure).build();
    }

    /**
     * Returns the value that the reader made from the file. Never blocks, so it can get called in every frame. Reading the file and checking it for changes happens in the background.
     *
     * @return NULL if the file didn't get read yet, or if reading it fails. If it fails later, the old value stays. Files that don't exist or that placeholders can't read have the missing value from the
     *         constructor.
     */
    @Nullable
    public V get(@NotNull String path) {
        Content<V> content = this.contents.get(path);
        return (content != null) ? content.value() : null;
    }

    /**
     * Like {@link #get(String)}, but always returns the current value inside of a {@link FreshValuesScope}, for code that changes a file and reads it right after that, or that only asks once.
     * That blocks until the file got read, but only if it changed since the last time.
     */
    @Nullable
    public V getFresh(@NotNull String path) {
        if (!FreshValuesScope.isActive()) return this.get(path);
        try {
            return this.load(path, this.contents.get(path)).value();
        } catch (IOException | RuntimeException ex) {
            logFailure(path, ex);
            return null;
        }
    }

    /**
     * Forgets all files, so they get read again.
     */
    public void clear() {
        this.contents.clear();
    }

    @NotNull
    private Content<V> load(@NotNull String path, @Nullable Content<V> previous) throws IOException {
        UserPathResolver.ResolvedPath resolvedPath;
        try {
            resolvedPath = this.pathResolver.resolve(path);
        } catch (IOException | RuntimeException ex) {
            // The path isn't valid or not allowed. That can change, for example if a link gets removed.
            return new Content<>(this.missingValue, null);
        }
        Path file = resolvedPath.path();
        if (!Files.isRegularFile(file)) return new Content<>(this.missingValue, null);
        // Has to get created before reading the file, so changes while reading it get noticed the next time
        FileSnapshot snapshot = FileSnapshot.of(file);
        if ((previous != null) && snapshot.equals(previous.snapshot())) return previous;
        // Links can change at any time, so this has to happen right before reading
        V value = Objects.requireNonNull(this.reader.read(resolvedPath.revalidate()), "The reader returned no value");
        return new Content<>(value, isReliable(snapshot) ? snapshot : null);
    }

    private static boolean isReliable(@NotNull FileSnapshot snapshot) {
        return (snapshot.lastModified() != null) && ((System.currentTimeMillis() - snapshot.lastModified().toMillis()) >= MIN_RELIABLE_AGE_MILLIS);
    }

    private static void logFailure(@NotNull String path, @NotNull Exception failure) {
        if (FAILURE_LOG_COOLDOWN.tryAcquire(path, System.currentTimeMillis())) LOGGER.error("[PERSEPHONE] Failed to read a file for a placeholder: {}", path, failure);
    }

    /**
     * @param snapshot The file when it got read. NULL if it has to get read again the next time, no matter if it changed.
     */
    private record Content<V>(@NotNull V value, @Nullable FileSnapshot snapshot) {
    }

    @FunctionalInterface
    public interface PathResolver {

        @NotNull
        UserPathResolver.ResolvedPath resolve(@NotNull String path) throws IOException;

    }

    @FunctionalInterface
    public interface Reader<V> {

        /**
         * Mostly runs in the background. Has to be thread-safe, because it can read multiple files at the same time.
         */
        @NotNull
        V read(@NotNull Path file) throws IOException;

    }

}
