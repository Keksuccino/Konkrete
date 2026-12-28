package de.keksuccino.persephone.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputHookTest {

    private final InputHook<KeyInputEvent> hook = new InputHook<>("test");
    private final List<String> calls = new ArrayList<>();

    @Test
    void higherPrioritiesRunFirstAndEqualOnesInOrder() {
        this.hook.before(event -> this.calls.add("default 1"));
        this.hook.before(-5, event -> this.calls.add("low"));
        this.hook.before(10, event -> this.calls.add("high"));
        this.hook.before(event -> this.calls.add("default 2"));
        this.send();
        assertEquals(List.of("high", "default 1", "default 2", "low"), this.calls);
    }

    @Test
    void listenersAfterTheGameGetTheSameEventWithTheResultOfTheScreen() {
        AtomicReference<KeyInputEvent> before = new AtomicReference<>();
        this.hook.before(event -> {
            before.set(event);
            assertFalse(event.reachedScreen());
        });
        this.hook.after(event -> {
            assertSame(before.get(), event);
            assertTrue(event.reachedScreen());
            assertTrue(event.isHandledByScreen());
            this.calls.add("after");
        });
        KeyInputEvent event = this.hook.start(createEvent());
        assertTrue(InputDispatcher.trackScreen(event, true));
        InputDispatcher.finish(event);
        assertEquals(List.of("after"), this.calls);
    }

    @Test
    void consumedInputReachesNobodyElse() {
        this.hook.before(event -> {
            this.calls.add("consumer");
            event.consume();
        });
        this.hook.before(event -> this.calls.add("before"));
        this.hook.after(event -> this.calls.add("after"));
        this.send();
        assertEquals(List.of("consumer"), this.calls);
    }

    @Test
    void failingListenersDontStopTheOthers() {
        this.hook.before(event -> { throw new IllegalStateException("Expected"); });
        this.hook.before(event -> this.calls.add("before"));
        this.hook.after(event -> { throw new IllegalStateException("Expected"); });
        this.hook.after(event -> this.calls.add("after"));
        this.send();
        assertEquals(List.of("before", "after"), this.calls);
    }

    @Test
    void isUnusedAgainAfterAllListenersGotRemoved() {
        assertTrue(this.hook.isUnused());
        InputHook.Listener before = this.hook.before(event -> this.calls.add("before"));
        InputHook.Listener after = this.hook.after(event -> this.calls.add("after"));
        assertFalse(this.hook.isUnused());
        before.remove();
        this.send();
        after.remove();
        after.remove();
        this.send();
        assertEquals(List.of("after"), this.calls);
        assertTrue(this.hook.isUnused());
    }

    // The game passes NULL if nobody listened when the input arrived
    @Test
    void inputWithoutEventGetsIgnored() {
        assertTrue(InputDispatcher.trackScreen(null, true));
        assertFalse(InputDispatcher.trackScreen(null, false));
        assertFalse(InputDispatcher.isConsumed(null));
        InputDispatcher.finish(null);
    }

    private void send() {
        InputDispatcher.finish(this.hook.start(createEvent()));
    }

    private static KeyInputEvent createEvent() {
        return new KeyInputEvent(null, new KeyEvent(InputConstants.KEY_A, InputConstants.KEYCODE_A, 0, false));
    }

}
