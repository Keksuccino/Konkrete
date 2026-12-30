package de.keksuccino.persephone.util;

import org.junit.jupiter.api.Test;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CloseableUtilsTest {

    @Test
    void everythingGetsClosedWithoutExceptions() {
        List<String> closed = new ArrayList<>();
        Closeable closeable = () -> {
            closed.add("closeable");
            throw new IOException();
        };
        AutoCloseable autoCloseable = () -> {
            closed.add("autoCloseable");
            throw new Exception();
        };
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(closeable));
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(autoCloseable));
        assertDoesNotThrow(() -> CloseableUtils.closeQuietly(null));
        assertEquals(List.of("closeable", "autoCloseable"), closed);
    }

    @Test
    void problemsWhileClosingGetAttachedToTheFirstOne() {
        IOException problem = new IOException("first");
        List<Throwable> closeProblems = List.of(new IOException("second"), new IllegalStateException("third"), new StackOverflowError("fourth"));
        for (Throwable closeProblem : closeProblems) CloseableUtils.closeAfterProblem(() -> sneakyThrow(closeProblem), problem);
        CloseableUtils.closeAfterProblem(null, problem);
        assertEquals(closeProblems, List.of(problem.getSuppressed()));
    }

    /** Java doesn't allow to attach a problem to itself. */
    @Test
    void theSameProblemTwiceIsFine() {
        IOException problem = new IOException("first");
        assertDoesNotThrow(() -> CloseableUtils.closeAfterProblem(() -> sneakyThrow(problem), problem));
        assertEquals(0, problem.getSuppressed().length);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> void sneakyThrow(Throwable problem) throws T {
        throw (T) problem;
    }

}
