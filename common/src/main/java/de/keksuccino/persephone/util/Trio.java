package de.keksuccino.persephone.util;

import org.jetbrains.annotations.NotNull;

/**
 * Three values that belong together, like {@link Pair} for two. Every value can be NULL and can get replaced.
 * <p>
 * There is no {@code equals} method, so two trios with the same values are not equal. Not thread-safe.
 *
 * @param <F> The type of the first value.
 * @param <S> The type of the second value.
 * @param <T> The type of the third value.
 */
public class Trio<F, S, T> {

    /** The first value. */
    protected F first;
    /** The second value. */
    protected S second;
    /** The third value. */
    protected T third;

    /**
     * Creates a trio.
     *
     * @param first The first value.
     * @param second The second value.
     * @param third The third value.
     * @param <F> The type of the first value.
     * @param <S> The type of the second value.
     * @param <T> The type of the third value.
     * @return A new trio with all three values.
     */
    @NotNull
    public static <F, S, T> Trio<F, S, T> of(F first, S second, T third) {
        return new Trio<>(first, second, third);
    }

    /**
     * Only for subclasses, everything else uses {@link #of(Object, Object, Object)}.
     *
     * @param first The first value.
     * @param second The second value.
     * @param third The third value.
     */
    protected Trio(F first, S second, T third) {
        this.first = first;
        this.second = second;
        this.third = third;
    }

    /**
     * Gets the first value.
     *
     * @return The first value.
     */
    public F getFirst() {
        return this.first;
    }

    /**
     * Replaces the first value.
     *
     * @param first The new first value.
     */
    public void setFirst(F first) {
        this.first = first;
    }

    /**
     * Gets the second value.
     *
     * @return The second value.
     */
    public S getSecond() {
        return this.second;
    }

    /**
     * Replaces the second value.
     *
     * @param second The new second value.
     */
    public void setSecond(S second) {
        this.second = second;
    }

    /**
     * Gets the third value.
     *
     * @return The third value.
     */
    public T getThird() {
        return this.third;
    }

    /**
     * Replaces the third value.
     *
     * @param third The new third value.
     */
    public void setThird(T third) {
        this.third = third;
    }

}
