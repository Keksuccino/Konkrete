package de.keksuccino.persephone.threading;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(10)
class SerialExecutorTest {

    @Test
    void keepsTheOrderAndSurvivesFailures() throws Exception {
        SerialExecutor executor = new SerialExecutor(task -> Thread.ofVirtual().start(task));
        // Not thread-safe on purpose, because the executor has to take care of that
        List<Integer> results = new ArrayList<>();
        CountDownLatch done = new CountDownLatch(1);
        for (int i = 0; i < 1000; i++) {
            int number = i;
            executor.execute(() -> {
                results.add(number);
                if (number == 5) throw new IllegalStateException("Expected");
            });
        }
        executor.execute(done::countDown);
        done.await();
        assertEquals(IntStream.range(0, 1000).boxed().toList(), results);
    }

    @Test
    void worksAgainAfterARejection() {
        AtomicBoolean rejects = new AtomicBoolean(true);
        SerialExecutor executor = new SerialExecutor(task -> {
            if (rejects.get()) throw new RejectedExecutionException("Expected");
            task.run();
        });
        List<String> results = new ArrayList<>();
        assertThrows(RejectedExecutionException.class, () -> executor.execute(() -> results.add("rejected")));
        rejects.set(false);
        executor.execute(() -> {
            // Has to run after this one, not in the middle of it
            executor.execute(() -> results.add("second"));
            results.add("first");
        });
        assertEquals(List.of("first", "second"), results);
    }

    @Test
    void survivesForgottenTurns() {
        ArrayDeque<Runnable> turns = new ArrayDeque<>();
        SerialExecutor executor = new SerialExecutor(turns::add);
        List<String> results = new ArrayList<>();
        executor.execute(() -> results.add("first"));
        executor.execute(() -> results.add("second"));
        turns.clear();
        executor.execute(() -> results.add("third"));
        executor.execute(() -> results.add("fourth"));
        assertEquals(2, turns.size());
        turns.poll().run();
        assertEquals(List.of("first", "second", "third"), results);
        turns.poll().run();
        assertEquals(4, results.size());
    }

}
