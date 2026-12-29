package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.lifecycle.ClientHooks;

/**
 * Counts the frames the game renders, for code that has to know if something also got rendered in the last frame. This works at every frame rate, unlike comparing times.
 *
 * <pre>{@code
 * private long lastFrame = -2L;
 *
 * long frame = FrameCounter.get();
 * boolean justAppeared = (frame - this.lastFrame) > 1L;
 * this.lastFrame = frame;
 * }</pre>
 *
 * <p>The field has to start with -2. The counter starts at 0 when something uses this class for the first time, so with 0, it would look like the thing already got rendered right before.</p>
 *
 * <p>The number goes up at the very start of a frame, so it's the same while screens and the HUD collect what they want to render and while the GPU renders it.</p>
 */
public final class FrameCounter {

    private static long frame;

    static {
        ClientHooks.FRAME_START.register(() -> frame++);
    }

    private FrameCounter() {
    }

    /**
     * The number of the current frame. It starts at 0 when something uses this class for the first time, so only the distance between two numbers means something.
     */
    public static long get() {
        return frame;
    }

}
