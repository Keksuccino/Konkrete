package de.keksuccino.persephone.placeholder;

import de.keksuccino.persephone.util.BoundedConcurrentCache;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Keeps parse results for the caching duration (see {@link PlaceholderParser#setCachingDuration}),
 * so texts that get parsed every frame only get parsed again when their result can have changed.
 *
 * <p>Results are keyed by the text as it got passed to the parser, before any processor ran. Whole texts and the values of parameters
 * have separate caches: values don't get their formatting codes converted, so their results differ from the result of the same text
 * parsed on its own.</p>
 *
 * <p>Parses inside a {@link FreshValuesScope} don't read either cache, because code in there reads values right after changing them, but they still
 * store their results, so rendering gets the fresh results too. See {@link PlaceholderEvaluator.ParsingContext#readCachedResults()}.</p>
 *
 * <p>The keys don't contain the {@link LocalVariables} of a parse. So parses with local variables only get results that never had a {@code $$} reference in them, and only store such results, because
 * these are the same for all variables.</p>
 */
final class PlaceholderResultCache {

    static final long DEFAULT_CACHING_DURATION_MILLIS = 30L;

    // Results get stored again every caching duration, in the order their texts get parsed, so with first-in-first-out eviction, a cache with fewer entries
    // than there are texts with placeholders on the screen evicts every result before it gets used, and all texts get parsed every frame like without caching.
    private static final int TEXT_CACHE_MAX_ENTRIES = 4096;
    // The weight limits are sized for PlaceholderParser#MAX_TEXT_LENGTH, see there. An entry weighs its text plus its result.
    private static final long TEXT_CACHE_MAX_WEIGHT = 4_194_304L;
    private static final int VALUE_CACHE_MAX_ENTRIES = 4096;
    private static final long VALUE_CACHE_MAX_WEIGHT = 2_097_152L;
    private static final long ENTRY_OVERHEAD_WEIGHT = 64L;

    // String length is measured in retained UTF-16 code units, with a fixed allowance for each entry's objects.
    private static final BoundedConcurrentCache<String, CachedResult> TEXT_RESULTS = new BoundedConcurrentCache<>(TEXT_CACHE_MAX_ENTRIES, TEXT_CACHE_MAX_WEIGHT, (text, cached) -> ENTRY_OVERHEAD_WEIGHT + text.length() + cached.result().length());
    private static final BoundedConcurrentCache<String, CachedResult> VALUE_RESULTS = new BoundedConcurrentCache<>(VALUE_CACHE_MAX_ENTRIES, VALUE_CACHE_MAX_WEIGHT, (text, cached) -> ENTRY_OVERHEAD_WEIGHT + text.length() + cached.result().length());

    private static final Object SETTINGS_LOCK = new Object();
    /** Guarded by the lock. */
    private static final Map<String, LongSupplier> CACHING_DURATIONS = new LinkedHashMap<>();
    private static volatile CachingSettings cachingSettings = new CachingSettings(0L, new LongSupplier[0]);

    private PlaceholderResultCache() {
    }

    @NotNull
    static CachingSettings cachingSettings() {
        return cachingSettings;
    }

    /**
     * @param durationMillis NULL removes the duration of the mod.
     */
    static void setCachingDuration(@NotNull String modId, @Nullable LongSupplier durationMillis) {
        Objects.requireNonNull(modId);
        synchronized (SETTINGS_LOCK) {
            if (durationMillis != null) {
                CACHING_DURATIONS.put(modId, durationMillis);
            } else {
                CACHING_DURATIONS.remove(modId);
            }
            publishSettingsLocked();
        }
    }

    /**
     * Makes every result cached so far unusable, the same way a new caching duration does. Parses that are still running store their
     * result with the revision they started with, so the cache rejects them as well.
     */
    static void clearResults() {
        synchronized (SETTINGS_LOCK) {
            publishSettingsLocked();
        }
    }

    private static void publishSettingsLocked() {
        cachingSettings = new CachingSettings(cachingSettings.revision() + 1L, CACHING_DURATIONS.values().toArray(LongSupplier[]::new));
    }

    /**
     * @param value If the text is the value of a parameter.
     * @return The cached result, or null if there is none that is still usable for the context.
     */
    @Nullable
    static CachedResult get(@NotNull String text, boolean value, @NotNull PlaceholderEvaluator.ParsingContext context) {
        CachedResult cached = (value ? VALUE_RESULTS : TEXT_RESULTS).get(text);
        return ((cached != null) && cached.isUsableFor(context, System.currentTimeMillis())) ? cached : null;
    }

    /**
     * @param value If the text is the value of a parameter.
     * @param references See {@link CachedResult#references()}. Must never be true for a parse with {@link LocalVariables}.
     */
    static void put(@NotNull String text, @NotNull String result, boolean value, boolean references, @NotNull PlaceholderEvaluator.ParsingContext context) {
        (value ? VALUE_RESULTS : TEXT_RESULTS).put(text, new CachedResult(result, references, System.currentTimeMillis(), context.processors().revision(), context.cachingRevision()));
    }

    /**
     * Never changed after it got published.
     */
    record CachingSettings(long revision, @NotNull LongSupplier[] durations) {

        /**
         * @return The shortest duration of all mods, or the default one if no mod set one. 0 if caching is off.
         */
        long durationMillis() {
            LongSupplier[] durations = this.durations;
            if (durations.length == 0) return DEFAULT_CACHING_DURATION_MILLIS;
            long shortest = Long.MAX_VALUE;
            for (LongSupplier duration : durations) {
                shortest = Math.min(shortest, duration.getAsLong());
            }
            return Math.max(0L, shortest);
        }

    }

    /**
     * Revisions are validity tokens, not just diagnostics. An old parse may finish after a processor or caching settings
     * change and overwrite the same cache slot; a later parse must reject that value instead of observing old logic.
     *
     * @param references If there could have been a {@code $$} reference in the text or in something its placeholders returned, so {@link LocalVariables} could change the result.
     */
    record CachedResult(@NotNull String result, boolean references, long cachedAtMillis, long processorRevision, long cachingRevision) {

        private boolean isUsableFor(@NotNull PlaceholderEvaluator.ParsingContext context, long nowMillis) {
            if ((this.processorRevision != context.processors().revision()) || (this.cachingRevision != context.cachingRevision())) return false;
            if (this.references && !context.variables().isEmpty()) return false;
            if (nowMillis < this.cachedAtMillis) return false;
            return (nowMillis - this.cachedAtMillis) < context.cachingDurationMillis();
        }

    }

}
