package de.keksuccino.persephone.util;

/**
 * The same as {@link java.util.function.Function}, but its method has another name. Only exists for the methods that use it, like {@link ObjectUtils#isTrueForAll}. For everything else, use
 * {@code Function}. Lambdas and method references work with both.
 *
 * @param <C> The type of the object that gets consumed.
 * @param <R> The type of the object that gets returned.
 */
@FunctionalInterface
public interface ConsumingSupplier<C, R> {

    /**
     * Consumes the object and returns the one that belongs to it.
     *
     * @param consumes The object to consume.
     * @return The object that belongs to the consumed one.
     */
    R get(C consumes);

}
