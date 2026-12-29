package de.keksuccino.persephone.util;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds an object that can get replaced. Useful for lambdas and anonymous classes, because they can't change local variables:
 *
 * <pre>{@code
 * ObjectHolder<String> longest = ObjectHolder.of("");
 * names.forEach(name -> {
 *     if (name.length() > longest.get().length()) longest.set(name);
 * });
 * }</pre>
 *
 * Not thread-safe. Use {@link java.util.concurrent.atomic.AtomicReference} if multiple threads need the object.
 *
 * @param <T> The type of the object.
 */
public class ObjectHolder<T> {

    private T object;

    /**
     * Creates a holder.
     *
     * @param object The object at the start, which can be NULL.
     * @param <T> The type of the object.
     * @return A new holder with the object.
     */
    @NotNull
    public static <T> ObjectHolder<T> of(@Nullable T object) {
        return new ObjectHolder<>(object);
    }

    /**
     * Only for subclasses, everything else uses {@link #of(Object)}.
     *
     * @param object The object at the start, which can be NULL.
     */
    protected ObjectHolder(@Nullable T object) {
        this.object = object;
    }

    /**
     * Gets the object that currently is in the holder.
     *
     * @return The current object, or NULL if there is none.
     */
    public T get() {
        return this.object;
    }

    /**
     * Replaces the current object.
     *
     * @param object The new object, or NULL to remove the current one.
     */
    public void set(@Nullable T object) {
        this.object = object;
    }

}
