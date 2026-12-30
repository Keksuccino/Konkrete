package de.keksuccino.persephone.media.video.player;

import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.device.GpuOutOfMemoryException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Decides how a video goes on after the GPU couldn't show one of its pictures. There are two cases:
 * <ul>
 *     <li><b>The GPU can't do what the conversion needs</b>, for example because the driver has a problem with the shader or with a texture format. From then on, the CPU converts all pictures of the video. That only needs
 *     what the game itself needs for its own textures.</li>
 *     <li><b>There is no memory left.</b> Converted pictures need more than twice as much of it, so that would make it worse. Instead, the video waits and tries it again. Meanwhile, the old picture stays on the screen and the
 *     sound goes on. Most of the time, the memory gets free again soon, for example after a resource reload. If not, the video fails after a few tries.</li>
 * </ul>
 * If even converted pictures fail, that's always the second case. Only for the render thread, except for {@link #isConvertingOnCpu()}.
 */
final class UploadRecovery {

    private static final Logger LOGGER = LogManager.getLogger();
    /** How long the video waits before the second try. The time doubles with every other try, so all of them together take 15 seconds. */
    static final long FIRST_DELAY_NANOS = 500_000_000L;
    static final int MAX_FAILURES = 6;

    private final String label;
    private volatile boolean convertingOnCpu;
    /** How many times in a row there was no memory. */
    private int failures;
    private long nextTry;

    /**
     * @param label The name of the video for the log.
     */
    UploadRecovery(@NotNull String label) {
        this.label = label;
    }

    /**
     * If the pictures have to get converted before they go to the GPU. Works on any thread. Never changes back.
     */
    boolean isConvertingOnCpu() {
        return this.convertingOnCpu;
    }

    /**
     * If it's too early for the next try.
     *
     * @param now From {@link System#nanoTime()}, like in the other methods.
     */
    boolean isWaiting(long now) {
        return (this.failures > 0) && ((now - this.nextTry) < 0L);
    }

    void onSuccess() {
        this.failures = 0;
    }

    /**
     * Has to get called for every problem of the GPU. After it, the same picture can get tried again as soon as {@link #isWaiting} is false, but maybe it has to get converted then.
     *
     * @param converted If the picture was converted already.
     * @throws RuntimeException The problem itself, if there is no way to go on.
     */
    void onFailure(@NotNull RuntimeException problem, boolean converted, long now) {
        // Nothing works anymore then, not even the game itself
        if (problem instanceof GpuDeviceLossException) throw problem;
        if (!converted && !isOutOfMemory(problem)) {
            LOGGER.error("[PERSEPHONE] The GPU can't convert the colors of {}, so the CPU has to do it. That's slower.", this.label, problem);
            this.convertingOnCpu = true;
            return;
        }
        if (++this.failures >= MAX_FAILURES) throw problem;
        if (this.failures == 1) LOGGER.warn("[PERSEPHONE] The GPU has no memory for the pictures of {}. Trying it again in a moment.", this.label, problem);
        this.nextTry = now + (FIRST_DELAY_NANOS << (this.failures - 1));
    }

    /**
     * Only OpenGL has an exception for it. With Vulkan, the message starts with the name of the error, which is VK_ERROR_OUT_OF_DEVICE_MEMORY or VK_ERROR_OUT_OF_HOST_MEMORY.
     */
    private static boolean isOutOfMemory(RuntimeException problem) {
        String message = problem.getMessage();
        return (problem instanceof GpuOutOfMemoryException) || ((message != null) && message.startsWith("VK_ERROR_OUT_OF_") && message.contains("_MEMORY"));
    }

}
