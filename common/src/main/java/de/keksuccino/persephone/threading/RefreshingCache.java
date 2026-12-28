package de.keksuccino.persephone.threading;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.time.Duration;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;
import java.util.function.ToLongBiFunction;

/**
 * Keeps values that take long to load, like everything from the web. Asking for a value never blocks, so it is safe in the main thread and in every frame.
 *
 * <ul>
 *     <li>Values get loaded in the background as soon as someone asks for them. The old value stays available until the new one is there, also if loading it fails.</li>
 *     <li>Every value only gets loaded once at a time, no matter how many threads ask for it.</li>
 *     <li>If there are too many values, the ones that nobody asked for the longest get removed, but never ones that get used right now.</li>
 * </ul>
 */
public final class RefreshingCache<K, V> {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Values stay at least this long after someone asked for them, even if there are too many. Otherwise, showing more values than allowed would load all of them again in every frame. */
    private static final long MIN_IDLE_NANOS = Duration.ofSeconds(10L).toNanos();

    private final Loader<K, V> loader;
    private final String threadName;
    private final ToLongBiFunction<K, V> refreshAfterNanos;
    private final long retryAfterNanos;
    private final int maxEntries;
    private final Semaphore loadPermits;
    private final BiConsumer<K, Exception> failureListener;
    private final BiConsumer<K, V> removalListener;
    private final LongSupplier clockNanos;
    /**
     * Sorted by the last access, starting with the oldest one. Only gets used while holding the lock of this map. Code of others, including everything that waits for a task, must never run while
     * holding the lock, because it could use the cache as well.
     */
    private final LinkedHashMap<K, Entry<V>> entries = new LinkedHashMap<>(16, 0.75F, true);

    private RefreshingCache(@NotNull Builder<K, V> builder) {
        this.loader = builder.loader;
        this.threadName = builder.threadName;
        this.refreshAfterNanos = builder.refreshAfterNanos;
        this.retryAfterNanos = builder.retryAfterNanos;
        this.maxEntries = builder.maxEntries;
        this.loadPermits = new Semaphore(builder.maxParallelLoads, true);
        this.failureListener = builder.failureListener;
        this.removalListener = builder.removalListener;
        this.clockNanos = builder.clockNanos;
    }

    /**
     * @param threadName The name of the background threads.
     * @param loader Loads the values in the background.
     */
    @NotNull
    public static <K, V> Builder<K, V> builder(@NotNull String threadName, @NotNull Loader<K, V> loader) {
        return new Builder<>(threadName, loader);
    }

    /**
     * Never blocks. Starts loading the value if it is missing or too old.
     *
     * @return The last loaded value, or NULL if there is none yet.
     */
    @Nullable
    public V get(@NotNull K key) {
        Map<K, Entry<V>> removedEntries = new HashMap<>(0);
        try {
            synchronized (this.entries) {
                Entry<V> entry = this.getOrCreateEntry(key, removedEntries);
                if (this.needsLoad(entry)) this.startLoad(key, entry);
                return entry.value;
            }
        } finally {
            removedEntries.forEach(this::finishRemoval);
        }
    }

    /**
     * Like {@link #get(Object)}, but never starts loading.
     */
    @Nullable
    public V getIfLoaded(@NotNull K key) {
        synchronized (this.entries) {
            Entry<V> entry = this.findEntry(key);
            return (entry != null) ? entry.value : null;
        }
    }

    /**
     * Never blocks and never starts loading.
     */
    @NotNull
    public State getState(@NotNull K key) {
        synchronized (this.entries) {
            Entry<V> entry = this.entries.get(key);
            if (entry == null) return State.UNKNOWN;
            if (entry.value != null) return State.LOADED;
            if (entry.task != null) return State.LOADING;
            return (entry.failure != null) ? State.FAILED : State.UNKNOWN;
        }
    }

    /**
     * @return Why loading the value failed the last time, or NULL if it didn't. There can still be an older value.
     */
    @Nullable
    public Exception getFailure(@NotNull K key) {
        synchronized (this.entries) {
            Entry<V> entry = this.entries.get(key);
            return (entry != null) ? entry.failure : null;
        }
    }

    /**
     * Like {@link #get(Object)}, but for code that has to wait for the value. Cancelling the returned future doesn't stop loading, because others may wait for the value too.
     *
     * @return Completes right away if there is a value that is not too old. Fails if the value can't get loaded, even if there is an older one.
     */
    @NotNull
    public CompletableFuture<V> load(@NotNull K key) {
        Map<K, Entry<V>> removedEntries = new HashMap<>(0);
        try {
            synchronized (this.entries) {
                Entry<V> entry = this.getOrCreateEntry(key, removedEntries);
                if (this.needsLoad(entry)) this.startLoad(key, entry);
                if (entry.task != null) return entry.task.copy();
                return (entry.failure != null) ? CompletableFuture.failedFuture(entry.failure) : CompletableFuture.completedFuture(entry.value);
            }
        } finally {
            removedEntries.forEach(this::finishRemoval);
        }
    }

    /**
     * Loads the value again, no matter how old it is. The old one stays available until then.
     *
     * @see #load(Object)
     */
    @NotNull
    public CompletableFuture<V> refresh(@NotNull K key) {
        Map<K, Entry<V>> removedEntries = new HashMap<>(0);
        try {
            synchronized (this.entries) {
                Entry<V> entry = this.getOrCreateEntry(key, removedEntries);
                if (entry.task == null) this.startLoad(key, entry);
                return entry.task.copy();
            }
        } finally {
            removedEntries.forEach(this::finishRemoval);
        }
    }

    /**
     * Removes the value and stops loading it.
     */
    public void remove(@NotNull K key) {
        Entry<V> entry;
        synchronized (this.entries) {
            entry = this.entries.remove(key);
            if (entry != null) entry.removed = true;
        }
        if (entry != null) this.finishRemoval(key, entry);
    }

    /**
     * Removes all values and stops everything that gets loaded right now.
     */
    public void clear() {
        Map<K, Entry<V>> removedEntries;
        synchronized (this.entries) {
            removedEntries = new HashMap<>(this.entries);
            removedEntries.values().forEach(entry -> entry.removed = true);
            this.entries.clear();
        }
        removedEntries.forEach(this::finishRemoval);
    }

    public int size() {
        synchronized (this.entries) {
            return this.entries.size();
        }
    }

    // ---------------------------------------- Entries ----------------------------------------

    /**
     * Has to get called while holding the lock.
     */
    @Nullable
    private Entry<V> findEntry(@NotNull K key) {
        Entry<V> entry = this.entries.get(Objects.requireNonNull(key));
        if (entry != null) entry.lastUsedNanos = this.clockNanos.getAsLong();
        return entry;
    }

    /**
     * Has to get called while holding the lock.
     *
     * @param removedEntries Gets everything that had to make space. The caller has to call {@link #finishRemoval} for it after releasing the lock.
     */
    @NotNull
    private Entry<V> getOrCreateEntry(@NotNull K key, @NotNull Map<K, Entry<V>> removedEntries) {
        Entry<V> entry = this.findEntry(key);
        if (entry != null) return entry;
        long now = this.clockNanos.getAsLong();
        if (this.entries.size() >= this.maxEntries) this.removeUnusedEntries(now, removedEntries);
        entry = new Entry<>();
        entry.lastUsedNanos = now;
        this.entries.put(key, entry);
        return entry;
    }

    private void removeUnusedEntries(long now, @NotNull Map<K, Entry<V>> removedEntries) {
        Iterator<Map.Entry<K, Entry<V>>> iterator = this.entries.entrySet().iterator();
        while (iterator.hasNext() && (this.entries.size() >= this.maxEntries)) {
            Map.Entry<K, Entry<V>> oldest = iterator.next();
            // All following ones got used even later
            if ((now - oldest.getValue().lastUsedNanos) < MIN_IDLE_NANOS) return;
            // Someone could wait for it
            if (oldest.getValue().task != null) continue;
            iterator.remove();
            oldest.getValue().removed = true;
            removedEntries.put(oldest.getKey(), oldest.getValue());
        }
    }

    /**
     * Must never get called while holding the lock. The entry can't change anymore after it got marked as removed.
     */
    private void finishRemoval(@NotNull K key, @NotNull Entry<V> entry) {
        if (entry.task != null) entry.task.cancel(true);
        if (entry.value != null) this.notifyListener(this.removalListener, key, entry.value);
    }

    private <T> void notifyListener(@NotNull BiConsumer<K, T> listener, @NotNull K key, @NotNull T value) {
        try {
            listener.accept(key, value);
        } catch (RuntimeException ex) {
            LOGGER.error("[PERSEPHONE] The listener of a cache failed!", ex);
        }
    }

    // ---------------------------------------- Loading ----------------------------------------

    private boolean needsLoad(@NotNull Entry<V> entry) {
        if (entry.task != null) return false;
        long age = this.clockNanos.getAsLong() - entry.finishedAtNanos;
        if (entry.failure != null) return age >= this.retryAfterNanos;
        return (entry.value == null) || (age >= entry.refreshAfterNanos);
    }

    /**
     * Has to get called while holding the lock, so the background thread can't finish before the entry knows the task.
     */
    private void startLoad(@NotNull K key, @NotNull Entry<V> entry) {
        V previousValue = entry.value;
        entry.task = BackgroundTask.start(this.threadName, () -> {
            try {
                V value = this.loadLimited(key, previousValue);
                // Happens before the task completes, so everyone who waited for the task also finds the value in the cache
                this.finishLoad(key, entry, value, null);
                return value;
            } catch (Throwable ex) {
                this.finishLoad(key, entry, null, (ex instanceof Exception exception) ? exception : new IllegalStateException("Failed to load value", ex));
                throw ex;
            }
        });
    }

    @NotNull
    private V loadLimited(@NotNull K key, @Nullable V previousValue) throws Exception {
        this.loadPermits.acquire();
        try {
            return Objects.requireNonNull(this.loader.load(key, previousValue), "The loader returned no value");
        } finally {
            this.loadPermits.release();
        }
    }

    private void finishLoad(@NotNull K key, @NotNull Entry<V> entry, @Nullable V value, @Nullable Exception failure) {
        V unusedValue = null;
        boolean removed;
        long refreshAfterNanos = (value != null) ? this.refreshAfterNanos.applyAsLong(key, value) : 0L;
        synchronized (this.entries) {
            removed = entry.removed;
            if (removed) {
                unusedValue = value;
            } else {
                entry.task = null;
                entry.finishedAtNanos = this.clockNanos.getAsLong();
                entry.failure = failure;
                if (value != null) {
                    unusedValue = entry.value;
                    entry.value = value;
                    entry.refreshAfterNanos = refreshAfterNanos;
                }
            }
        }
        // The loader can return the old value again if it is still up to date
        if ((unusedValue != null) && (removed || (unusedValue != value))) this.notifyListener(this.removalListener, key, unusedValue);
        // If nobody needs the value anymore, the failure only is there because the work got stopped
        if ((failure != null) && !removed) this.notifyListener(this.failureListener, key, failure);
    }

    /**
     * Only gets used while holding the lock of the cache, except if it got removed.
     */
    private static final class Entry<V> {

        @Nullable
        private V value;
        @Nullable
        private Exception failure;
        /** NULL if the value doesn't get loaded right now. */
        @Nullable
        private BackgroundTask<V> task;
        private long finishedAtNanos;
        /** Belongs to the current value. */
        private long refreshAfterNanos;
        private long lastUsedNanos;
        private boolean removed = false;

    }

    public enum State {

        /** Nobody asked for the value yet. */
        UNKNOWN,
        /** The value gets loaded for the first time. */
        LOADING,
        /** There is a value, but it can be an old one if loading a newer one failed. */
        LOADED,
        /** Loading the value failed and there is no older one. */
        FAILED

    }

    @FunctionalInterface
    public interface Loader<K, V> {

        /**
         * Runs in a background thread, which gets interrupted if nobody needs the value anymore.
         *
         * @param previousValue The value that gets replaced, or NULL if there is none. Return it if it is still up to date.
         */
        @NotNull V load(@NotNull K key, @Nullable V previousValue) throws Exception;

    }

    public static final class Builder<K, V> {

        private final String threadName;
        private final Loader<K, V> loader;
        private ToLongBiFunction<K, V> refreshAfterNanos = (key, value) -> Long.MAX_VALUE;
        private long retryAfterNanos = Duration.ofSeconds(30L).toNanos();
        private int maxEntries = 256;
        private int maxParallelLoads = 8;
        private BiConsumer<K, Exception> failureListener = (key, failure) -> {};
        private BiConsumer<K, V> removalListener = (key, value) -> {};
        private LongSupplier clockNanos = System::nanoTime;

        private Builder(@NotNull String threadName, @NotNull Loader<K, V> loader) {
            this.threadName = Objects.requireNonNull(threadName);
            this.loader = Objects.requireNonNull(loader);
        }

        /**
         * How old a value can get before it gets loaded again. By default, values never get too old.
         */
        @NotNull
        public Builder<K, V> refreshAfter(@NotNull Duration age) {
            long nanos = toNanos(age);
            this.refreshAfterNanos = (key, value) -> nanos;
            return this;
        }

        /**
         * For values that don't get too old at the same speed, like local files and files from the web. Use {@code ChronoUnit.FOREVER.getDuration()} for values that never get too old.
         *
         * @param age Gets called once for every loaded value, in the background thread. If it throws an exception, loading the value failed.
         */
        @NotNull
        public Builder<K, V> refreshAfter(@NotNull BiFunction<? super K, ? super V, Duration> age) {
            Objects.requireNonNull(age);
            this.refreshAfterNanos = (key, value) -> toNanos(age.apply(key, value));
            return this;
        }

        /**
         * How long to wait before trying it again if loading a value failed. 30 seconds by default.
         */
        @NotNull
        public Builder<K, V> retryAfter(@NotNull Duration delay) {
            this.retryAfterNanos = toNanos(delay);
            return this;
        }

        /**
         * How many values the cache keeps. If more than that got used within the last seconds, it keeps all of them for now. 256 by default.
         */
        @NotNull
        public Builder<K, V> maxEntries(int maxEntries) {
            this.maxEntries = Math.max(1, maxEntries);
            return this;
        }

        /**
         * How many values can get loaded at the same time. 8 by default.
         */
        @NotNull
        public Builder<K, V> maxParallelLoads(int maxParallelLoads) {
            this.maxParallelLoads = Math.max(1, maxParallelLoads);
            return this;
        }

        /**
         * Gets called in the background thread every time loading a value fails. By default, failures only are available through {@link RefreshingCache#getFailure(Object)}.
         */
        @NotNull
        public Builder<K, V> onFailure(@NotNull BiConsumer<K, Exception> listener) {
            this.failureListener = Objects.requireNonNull(listener);
            return this;
        }

        /**
         * Gets called with every value that isn't in the cache anymore, because it got removed or replaced. Good for values that have to get closed, like textures. Can happen in every thread,
         * and shortly after someone got the value out of the cache, so it's best to close it with {@link ClientExecutor}, which waits until the next frame.
         */
        @NotNull
        public Builder<K, V> onRemoved(@NotNull BiConsumer<K, V> listener) {
            this.removalListener = Objects.requireNonNull(listener);
            return this;
        }

        @NotNull
        Builder<K, V> clock(@NotNull LongSupplier clockNanos) {
            this.clockNanos = clockNanos;
            return this;
        }

        /**
         * Unlike {@link Duration#toNanos()}, this also works with extremely long durations.
         */
        private static long toNanos(@NotNull Duration duration) {
            return Math.max(0L, TimeUnit.NANOSECONDS.convert(duration));
        }

        @NotNull
        public RefreshingCache<K, V> build() {
            return new RefreshingCache<>(this);
        }

    }

}
