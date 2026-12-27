package de.keksuccino.persephone.web;

import de.keksuccino.persephone.threading.RefreshingCache;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

/**
 * Keeps web content in the memory and updates it in the background. Asking for content never blocks, so it is safe in the main thread and in every frame.
 *
 * <pre>{@code
 * private static final WebCache<List<String>> NEWS = WebCache.builder(WebContent::lines).refreshAfter(Duration.ofMinutes(5)).build();
 *
 * // NULL until the content is there
 * List<String> news = NEWS.get("https://example.com/news.txt");
 * }</pre>
 */
public final class WebCache<T> {

    private static final Logger LOGGER = LogManager.getLogger();

    private final Decoder<T> decoder;
    private final UnaryOperator<WebRequest> requestOptions;
    @Nullable
    private final WebDiskCache diskCache;
    private final RefreshingCache<String, Entry<T>> entries;

    private WebCache(@NotNull Builder<T> builder) {
        this.decoder = builder.decoder;
        this.requestOptions = builder.requestOptions;
        this.diskCache = builder.diskCache;
        RefreshingCache.Builder<String, Entry<T>> cacheBuilder = RefreshingCache.<String, Entry<T>>builder("Persephone-WebCache", this::loadEntry).retryAfter(builder.retryDelay).maxEntries(builder.maxEntries).onFailure(WebCache::logFailure);
        cacheBuilder.onRemoved((url, entry) -> builder.removalListener.accept(url, entry.value));
        if (builder.refreshInterval != null) cacheBuilder.refreshAfter(builder.refreshInterval);
        this.entries = cacheBuilder.build();
    }

    /**
     * @param decoder Turns the content into what the cache should keep, like {@code WebContent::text}. Runs in the background.
     */
    @NotNull
    public static <T> Builder<T> builder(@NotNull Decoder<T> decoder) {
        return new Builder<>(decoder);
    }

    /**
     * Never blocks. Starts loading the content if it is missing or too old.
     *
     * @return The last loaded content, or NULL if there is none yet.
     */
    @Nullable
    public T get(@NotNull String url) {
        Entry<T> entry = this.entries.get(url);
        if (entry == null) return null;
        // The content from the drive only is there to have something to show until the server answers. If that fails, the cache already knows when to try it again.
        if (entry.outdated && (this.entries.getFailure(url) == null)) this.entries.refresh(url);
        return entry.value;
    }

    /**
     * Like {@link #get(String)}, but for code that has to wait for the content. Fails if there is none and it can't get loaded.
     */
    @NotNull
    public CompletableFuture<T> load(@NotNull String url) {
        T value = this.get(url);
        return (value != null) ? CompletableFuture.completedFuture(value) : this.entries.load(url).thenApply(entry -> entry.value);
    }

    /**
     * Never blocks and never starts loading. {@link RefreshingCache.State#FAILED} means that the content can't get loaded right now, but the cache still tries it again from time to time.
     */
    @NotNull
    public RefreshingCache.State getState(@NotNull String url) {
        return this.entries.getState(url);
    }

    /**
     * @return Why loading the content failed the last time, or NULL if it didn't. There can still be older content.
     */
    @Nullable
    public Exception getFailure(@NotNull String url) {
        return this.entries.getFailure(url);
    }

    /**
     * Asks the server for newer content, no matter how old the current one is. That one stays available until then. Fails if the server can't be reached.
     */
    @NotNull
    public CompletableFuture<T> refresh(@NotNull String url) {
        // The first load only gets the content from the drive, if there is any
        return this.entries.refresh(url).thenCompose(entry -> entry.outdated ? this.entries.refresh(url) : CompletableFuture.completedFuture(entry)).thenApply(entry -> entry.value);
    }

    public void remove(@NotNull String url) {
        this.entries.remove(url);
    }

    /**
     * Removes everything from the memory and stops everything that gets loaded right now. Doesn't delete anything from the {@link WebDiskCache}.
     */
    public void clear() {
        this.entries.clear();
    }

    // ---------------------------------------- Loading ----------------------------------------

    @NotNull
    private Entry<T> loadEntry(@NotNull String url, @Nullable Entry<T> previous) throws IOException {
        WebRequest request = this.requestOptions.apply(WebRequest.get(url).limits(WebLimits.TEXT));
        String completeUrl = request.buildUrl().toString();
        if ((previous == null) && (this.diskCache != null)) {
            Entry<T> storedEntry = this.readStoredEntry(this.diskCache, completeUrl);
            if (storedEntry != null) return storedEntry;
        }
        WebContent known = (previous != null) ? previous.version : null;
        WebContent content = (this.diskCache != null) ? this.diskCache.fetchIfChanged(request, completeUrl, known) : request.fetchIfChanged(known);
        if (content == null) {
            Objects.requireNonNull(previous).outdated = false;
            return previous;
        }
        Entry<T> entry = new Entry<>(this.decoder.decode(content), content, false);
        // Only after decoding it, because servers can also send broken content, and that would be there again on the next launch
        if (this.diskCache != null) this.diskCache.store(completeUrl, content);
        return entry;
    }

    /**
     * @return NULL if there is no usable content on the drive.
     */
    @Nullable
    private Entry<T> readStoredEntry(@NotNull WebDiskCache diskCache, @NotNull String url) {
        WebContent content = diskCache.read(url);
        if (content == null) return null;
        try {
            return new Entry<>(this.decoder.decode(content), content, true);
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] The stored web content can't get used anymore, loading it again: {}", WebUrls.hideSecrets(url), ex);
            diskCache.delete(url);
            return null;
        }
    }

    private static void logFailure(@NotNull String url, @NotNull Exception failure) {
        if (!WebFailures.isStopped(failure)) LOGGER.error("[PERSEPHONE] Failed to load web content: {}", WebUrls.hideSecrets(url), failure);
    }

    private static final class Entry<T> {

        private final T value;
        /** Only the information about the content, because keeping its bytes in addition to the decoded value would waste memory. */
        private final WebContent version;
        /** If the content comes from the drive and the server didn't confirm yet that it is up to date. */
        private volatile boolean outdated;

        private Entry(@NotNull T value, @NotNull WebContent content, boolean outdated) {
            this.value = Objects.requireNonNull(value, "The decoder returned nothing");
            this.version = content.withoutBytes();
            this.outdated = outdated;
        }

    }

    @FunctionalInterface
    public interface Decoder<T> {

        /**
         * @throws IOException If the content isn't valid. Counts like a failed download then.
         */
        @NotNull T decode(@NotNull WebContent content) throws IOException;

    }

    public static final class Builder<T> {

        private final Decoder<T> decoder;
        private UnaryOperator<WebRequest> requestOptions = UnaryOperator.identity();
        @Nullable
        private WebDiskCache diskCache;
        @Nullable
        private Duration refreshInterval;
        private Duration retryDelay = Duration.ofSeconds(30L);
        private int maxEntries = 256;
        private BiConsumer<String, T> removalListener = (url, value) -> {};

        private Builder(@NotNull Decoder<T> decoder) {
            this.decoder = Objects.requireNonNull(decoder);
        }

        /**
         * How old content can get before the server gets asked for a newer version. If nothing changed and the server supports it, that doesn't download the content again. By default, content never gets too old.
         */
        @NotNull
        public Builder<T> refreshAfter(@NotNull Duration age) {
            this.refreshInterval = Objects.requireNonNull(age);
            return this;
        }

        /**
         * How long to wait before trying it again if loading failed. 30 seconds by default.
         */
        @NotNull
        public Builder<T> retryAfter(@NotNull Duration delay) {
            this.retryDelay = Objects.requireNonNull(delay);
            return this;
        }

        /**
         * How many URLs the cache can remember. The ones that nobody asked for the longest get removed first. 256 by default.
         *
         * @see RefreshingCache.Builder#maxEntries(int)
         */
        @NotNull
        public Builder<T> maxEntries(int maxEntries) {
            this.maxEntries = maxEntries;
            return this;
        }

        /**
         * Changes the options of all requests, for example to add a login or to set other limits than {@link WebLimits#TEXT}.
         */
        @NotNull
        public Builder<T> requestOptions(@NotNull UnaryOperator<WebRequest> options) {
            this.requestOptions = Objects.requireNonNull(options);
            return this;
        }

        /**
         * Also keeps the content on the drive, so it is there right away on the next launch and without an internet connection.
         */
        @NotNull
        public Builder<T> diskCache(@NotNull WebDiskCache diskCache) {
            this.diskCache = Objects.requireNonNull(diskCache);
            return this;
        }

        /**
         * Gets called with the URL and content of everything that isn't in the memory anymore. Good for content that has to get closed, like textures.
         *
         * @see RefreshingCache.Builder#onRemoved(BiConsumer)
         */
        @NotNull
        public Builder<T> onRemoved(@NotNull BiConsumer<String, T> listener) {
            this.removalListener = Objects.requireNonNull(listener);
            return this;
        }

        @NotNull
        public WebCache<T> build() {
            return new WebCache<>(this);
        }

    }

}
