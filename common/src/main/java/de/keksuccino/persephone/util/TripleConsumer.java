package de.keksuccino.persephone.util;

import java.util.Objects;

/**
 * A consumer that accepts three input arguments. Works like {@link java.util.function.Consumer} and {@link java.util.function.BiConsumer}, which accept one and two.
 *
 * @param <F> The type of the first argument.
 * @param <S> The type of the second argument.
 * @param <T> The type of the third argument.
 */
@FunctionalInterface
public interface TripleConsumer<F, S, T> {

    /**
     * Does something with the arguments.
     *
     * @param first The first argument.
     * @param second The second argument.
     * @param third The third argument.
     */
    void accept(F first, S second, T third);

    /**
     * Combines two consumers. If the first one throws an exception, the second one doesn't run.
     *
     * @param after The consumer that runs after this one, with the same arguments.
     * @return A new consumer that runs both.
     */
    default TripleConsumer<F, S, T> andThen(TripleConsumer<? super F, ? super S, ? super T> after) {
        Objects.requireNonNull(after, "after");
        return (first, second, third) -> {
            accept(first, second, third);
            after.accept(first, second, third);
        };
    }

}
