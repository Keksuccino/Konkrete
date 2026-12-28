package de.keksuccino.persephone.lifecycle;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientHookTest {

    private final ClientHook hook = new ClientHook("test");
    private final List<String> calls = new ArrayList<>();

    @Test
    void runsListenersInOrderUntilTheyGetRemoved() {
        ClientHook.Listener first = this.hook.register(() -> this.calls.add("first"));
        this.hook.register(() -> { throw new IllegalStateException("Expected"); });
        this.hook.register(() -> this.calls.add("second"));
        this.hook.run();
        first.remove();
        this.hook.run();
        assertEquals(List.of("first", "second", "second"), this.calls);
    }

    @Test
    void lastRunStartsWithTheNewestListenerAndIncludesNewOnes() {
        this.hook.register(() -> this.calls.add("oldest"));
        this.hook.register(() -> {
            this.calls.add("newest");
            this.hook.register(() -> this.calls.add("late"));
        });
        this.hook.runLastTime();
        this.hook.runLastTime();
        assertEquals(List.of("newest", "oldest", "late"), this.calls);
    }

    @Test
    void aSingleLastRunLeavesTheOthersAlone() {
        this.hook.register(() -> this.calls.add("other"));
        ClientHook.Listener listener = this.hook.register(() -> this.calls.add("single"));
        this.hook.runLastTime(listener);
        this.hook.runLastTime(listener);
        assertEquals(List.of("single"), this.calls);
        this.hook.runLastTime();
        assertEquals(List.of("single", "other"), this.calls);
    }

}
