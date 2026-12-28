package de.keksuccino.persephone.placeholder.placeholders;

import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Predicate;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * Waits for placeholders that load their content in the background. They have no event for that, because the game just asks them again in the next frame.
 */
public final class AsyncValues {

    private static final long MAX_WAIT_NANOS = Duration.ofSeconds(30L).toNanos();

    private AsyncValues() {
    }

    /**
     * Asks again and again until the condition accepts the value, or fails the test after some time.
     */
    public static <T> T await(@NotNull Supplier<T> value, @NotNull Predicate<T> condition) {
        long start = System.nanoTime();
        while (true) {
            T current = value.get();
            if (condition.test(current)) return current;
            if ((System.nanoTime() - start) > MAX_WAIT_NANOS) return fail("The value never became what it should be: " + current);
            LockSupport.parkNanos(1_000_000L);
        }
    }

}
