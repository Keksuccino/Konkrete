package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.lifecycle.ClientHooks;

/**
 * Counts the frames the game renders, for code that has to know if something also got rendered in the last frame. This works at every frame rate, unlike comparing times.
 *
 * <pre>{@code
 * long frame = FrameCounter.get();
 * boolean justAppeared = (frame - this.lastFrame) > 1L;
 * this.lastFrame = frame;
 * }</pre>
 *
 * <p>The number goes up at the very start of a frame, so it's the same while screens and the HUD collect what they want to render and while the GPU renders it. It starts to count when something uses this class for the first time.</p>
 */
public final class FrameCounter {

    private static long frame;

    static {
        ClientHooks.FRAME_START.register(() -> frame++);
    }

    private FrameCounter() {
    }

    public static long get() {
        return frame;
    }

}
