package de.keksuccino.persephone.util;

/**
 * This supplier consumes (first class parameter) an object and returns (second class parameter) another one. Works like {@link java.util.function.Function}.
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
