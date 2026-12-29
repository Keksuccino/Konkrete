package de.keksuccino.persephone.util;

import org.jetbrains.annotations.NotNull;

/**
 * Two values that belong together, for example to return both from one method. Every value can be NULL and can get replaced.
 * <p>
 * There is no {@code equals} method, so two pairs with the same values are not equal. Not thread-safe.
 *
 * @param <F> The type of the first value.
 * @param <S> The type of the second value.
 */
public class Pair<F, S> {

    /** The first value. */
    protected F key;
    /** The second value. */
    protected S value;

    /**
     * Creates a pair.
     *
     * @param key The first value.
     * @param value The second value.
     * @param <L> The type of the first value.
     * @param <R> The type of the second value.
     * @return A new pair with both values.
     */
    @NotNull
    public static <L, R> Pair<L, R> of(L key, R value) {
        return new Pair<>(key, value);
    }

    /**
     * Only for subclasses, everything else uses {@link #of(Object, Object)}.
     *
     * @param key The first value.
     * @param value The second value.
     */
    protected Pair(F key, S value) {
        this.key = key;
        this.value = value;
    }

    /**
     * Gets the first value.
     *
     * @return The first value.
     */
    public F getFirst() {
        return this.key;
    }

    /**
     * Replaces the first value.
     *
     * @param key The new first value.
     */
    public void setFirst(F key) {
        this.key = key;
    }

    /**
     * Gets the second value.
     *
     * @return The second value.
     */
    public S getSecond() {
        return this.value;
    }

    /**
     * Replaces the second value.
     *
     * @param value The new second value.
     */
    public void setSecond(S value) {
        this.value = value;
    }

}
