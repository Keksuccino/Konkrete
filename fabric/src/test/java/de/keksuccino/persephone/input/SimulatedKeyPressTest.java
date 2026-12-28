package de.keksuccino.persephone.input;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimulatedKeyPressTest {

    private final List<String> calls = new ArrayList<>();
    private Runnable onPress = () -> {};
    private long nanos = Long.MAX_VALUE - 50L;
    private SimulatedKeyPress press;

    @AfterEach
    void releaseKey() {
        this.press.release();
    }

    @Test
    void shortPressLastsForOneFullTick() {
        this.start(0L);
        // The end of the tick in which the press started
        ClientHooks.TICK_END.run();
        assertTrue(this.press.isPressed());
        this.tick();
        assertFalse(this.press.isPressed());
        this.tick();
        assertEquals(List.of("press", "release"), this.calls);
    }

    @Test
    void longPressGetsHeldUntilTheTimeIsOver() {
        this.start(100L);
        this.tick();
        this.nanos += 99L;
        this.tick();
        this.nanos += 1L;
        this.tick();
        this.tick();
        assertEquals(List.of("press", "hold", "hold", "hold", "release"), this.calls);
    }

    @Test
    void earlyReleaseOnlyHappensOnce() {
        this.start(100L);
        this.press.release();
        this.press.release();
        this.nanos += 100L;
        this.tick();
        assertEquals(List.of("press", "release"), this.calls);
    }

    @Test
    void canGetReleasedWhileTheGameHandlesThePress() {
        this.onPress = () -> this.press.release();
        this.start(100L);
        this.tick();
        assertFalse(this.press.isPressed());
        assertEquals(List.of("press", "release"), this.calls);
    }

    private void start(long durationNanos) {
        this.press = new SimulatedKeyPress(new RecordingTarget(), durationNanos, () -> this.nanos);
        this.press.start();
    }

    private void tick() {
        ClientHooks.TICK_START.run();
        ClientHooks.TICK_END.run();
    }

    private final class RecordingTarget implements KeyPressTarget {

        @Override
        public void press() {
            SimulatedKeyPressTest.this.calls.add("press");
            SimulatedKeyPressTest.this.onPress.run();
        }

        @Override
        public void hold() {
            SimulatedKeyPressTest.this.calls.add("hold");
        }

        @Override
        public void release() {
            SimulatedKeyPressTest.this.calls.add("release");
        }

    }

}
