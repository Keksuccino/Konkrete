package de.keksuccino.persephone.condition;

import de.keksuccino.persephone.placeholder.FreshValuesScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.lang.ref.WeakReference;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Remembers the result of conditions for a short time, for code that checks the same ones again and again, like in every frame.
 *
 * <pre>{@code
 * private final CachedConditions cachedConditions = new CachedConditions(() -> this.conditions, () -> MyMod.getOptions().cachingDuration.getValue());
 *
 * // In every frame
 * if (this.cachedConditions.isMet()) draw();
 * }</pre>
 *
 * <p>Most conditions are so cheap that this isn't needed. It helps if there are many of them, or if their parameters have slow placeholders. Everything that depends on the conditions then reacts later by up to the duration.</p>
 *
 * <p>Code inside of a {@link FreshValuesScope} always gets a new result, which also gets remembered. Works in every thread. Conditions that only work in the thread of the player aren't met in other ones, so these have their own results.</p>
 */
public final class CachedConditions {

    /** Increased by {@link #clearAll()}, which makes every result from before unusable. */
    private static final AtomicLong GLOBAL_GENERATION = new AtomicLong();

    private final Supplier<? extends ConditionNode> conditions;
    private final LongSupplier durationMillis;
    private final LongSupplier nanoTime;
    /** The same as {@link #GLOBAL_GENERATION}, but only for this object. */
    private final AtomicLong ownGeneration = new AtomicLong();
    /** The result from the thread that the player and the level of the context belong to, see {@link ConditionContext#isOnOwnThread()}. */
    @Nullable
    private volatile CachedResult ownThreadResult;
    /** The result from all other threads. */
    @Nullable
    private volatile CachedResult otherThreadsResult;

    /**
     * @param conditions Returns the current conditions. If it returns other ones than last time, for example because the user changed them, they get checked again.
     * @param durationMillis For how long a result gets used again. Gets asked for every check, so it can return the current value of an option, but has to be fast and thread-safe. 0 turns it off.
     */
    public CachedConditions(@NotNull Supplier<? extends ConditionNode> conditions, @NotNull LongSupplier durationMillis) {
        this(conditions, durationMillis, System::nanoTime);
    }

    CachedConditions(@NotNull Supplier<? extends ConditionNode> conditions, @NotNull LongSupplier durationMillis, @NotNull LongSupplier nanoTime) {
        this.conditions = Objects.requireNonNull(conditions);
        this.durationMillis = Objects.requireNonNull(durationMillis);
        this.nanoTime = Objects.requireNonNull(nanoTime);
    }

    /**
     * Checks the conditions for the player in front of the screen, see {@link ConditionContext#DEFAULT}.
     */
    public boolean isMet() {
        return this.isMet(ConditionContext.DEFAULT);
    }

    /**
     * Checks the conditions for a context. Only the result for the last context gets remembered, so always use the same object for the same thing, and one {@link CachedConditions} for every player.
     */
    public boolean isMet(@NotNull ConditionContext context) {
        ConditionNode conditions = this.conditions.get();
        long durationMillis = this.durationMillis.getAsLong();
        // While an instance is assumed to be met, results are only right for the code that assumes it
        if ((durationMillis <= 0L) || ConditionInstance.isAssuming()) return conditions.isMet(context);
        // Read before checking the conditions, so a clear that happens while checking also makes this result unusable
        long generation = this.getGeneration();
        long now = this.nanoTime.getAsLong();
        boolean ownThread = context.isOnOwnThread();
        CachedResult cached = ownThread ? this.ownThreadResult : this.otherThreadsResult;
        if ((cached != null) && cached.isUsable(conditions, context, generation, now, TimeUnit.MILLISECONDS.toNanos(durationMillis)) && !FreshValuesScope.isActive()) return cached.met();
        boolean met = conditions.isMet(context);
        CachedResult result = new CachedResult(conditions, new WeakReference<>(context), generation, now, met);
        if (ownThread) {
            this.ownThreadResult = result;
        } else {
            this.otherThreadsResult = result;
        }
        return met;
    }

    /**
     * Both only increase, so the sum is another one after every clear.
     */
    private long getGeneration() {
        return GLOBAL_GENERATION.get() + this.ownGeneration.get();
    }

    /**
     * Forgets the remembered result, for example after something changed that the conditions depend on.
     */
    public void clear() {
        this.ownGeneration.incrementAndGet();
    }

    /**
     * Forgets the remembered results of all mods, for example after something changed that many conditions could depend on. To read a value right after changing it, use a {@link FreshValuesScope} instead.
     */
    public static void clearAll() {
        GLOBAL_GENERATION.incrementAndGet();
    }

    /**
     * Never changes, so threads that read it while another one replaces it always see a complete result.
     *
     * @param context Weak, because it can have a player and a whole level in it, which must not stay in memory because of this.
     * @param generation The {@link #getGeneration()} from when the conditions got checked.
     */
    private record CachedResult(@NotNull ConditionNode conditions, @NotNull WeakReference<ConditionContext> context, long generation, long cachedAtNanos, boolean met) {

        private boolean isUsable(@NotNull ConditionNode conditions, @NotNull ConditionContext context, long currentGeneration, long nowNanos, long durationNanos) {
            if ((this.conditions != conditions) || (this.generation != currentGeneration) || !this.context.refersTo(context)) return false;
            // A negative age can only come from a clock that went backwards, so nobody knows how old the result is
            long age = nowNanos - this.cachedAtNanos;
            return (age >= 0L) && (age < durationNanos);
        }

    }

}
