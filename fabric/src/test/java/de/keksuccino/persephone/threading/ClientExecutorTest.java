package de.keksuccino.persephone.threading;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientExecutorTest {

    private final ClientExecutor executor = new ClientExecutor();

    @Test
    void runsTasksInOrderAndSurvivesFailures() {
        List<String> results = new ArrayList<>();
        this.executor.execute(() -> { throw new IllegalStateException("Expected"); });
        this.executor.execute(() -> results.add("first"));
        this.executor.execute(() -> results.add("second"));
        assertTrue(results.isEmpty());
        this.executor.runTasks();
        assertEquals(List.of("first", "second"), results);
    }

    @Test
    void endlessTasksDoNotFreezeTheGame() {
        AtomicInteger count = new AtomicInteger();
        SerialExecutor serialExecutor = new SerialExecutor(this.executor);
        Runnable endless = new Runnable() {

            @Override
            public void run() {
                count.incrementAndGet();
                serialExecutor.execute(this);
            }

        };
        serialExecutor.execute(endless);
        this.executor.runTasks();
        int countAfterFirstFrame = count.get();
        assertTrue(countAfterFirstFrame > 0);
        this.executor.runTasks();
        assertTrue(count.get() > countAfterFirstFrame);
    }

}
