package de.keksuccino.persephone.media.video.player;

import com.mojang.renderpearl.api.device.GpuDeviceLossException;
import com.mojang.renderpearl.api.device.GpuOutOfMemoryException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UploadRecoveryTest {

    /** Times of the computer can be negative, and overflow. */
    private static final long START = Long.MAX_VALUE - 1000L;

    private final UploadRecovery recovery = new UploadRecovery("test");

    @Test
    void theCpuTakesOverRightAwayIfTheGpuCanNotConvert() {
        assertFalse(this.recovery.isConvertingOnCpu());
        this.recovery.onFailure(new IllegalStateException("OpenGL error 1280"), false, START);
        assertTrue(this.recovery.isConvertingOnCpu());
        assertFalse(this.recovery.isWaiting(START));
        // It never goes back, because the shader would fail again
        this.recovery.onSuccess();
        assertTrue(this.recovery.isConvertingOnCpu());
    }

    @Test
    void waitsLongerAndLongerWithoutMemory() {
        // Converted pictures need more memory, so the CPU must not take over
        this.recovery.onFailure(new IllegalStateException("VK_ERROR_OUT_OF_DEVICE_MEMORY: Failed to create image"), false, START);
        assertFalse(this.recovery.isConvertingOnCpu());
        long now = START;
        long delay = UploadRecovery.FIRST_DELAY_NANOS;
        for (int failure = 2; failure < UploadRecovery.MAX_FAILURES; failure++) {
            assertTrue(this.recovery.isWaiting(now + delay - 1L));
            now += delay;
            assertFalse(this.recovery.isWaiting(now));
            this.recovery.onFailure(new GpuOutOfMemoryException("no memory"), false, now);
            delay *= 2L;
        }
        RuntimeException last = new GpuOutOfMemoryException("no memory");
        long end = now + delay;
        assertSame(last, assertThrows(GpuOutOfMemoryException.class, () -> this.recovery.onFailure(last, false, end)));
    }

    @Test
    void everySuccessStartsFromTheBeginning() {
        for (int i = 0; i < 3 * UploadRecovery.MAX_FAILURES; i++) {
            // The game needs the same things as converted pictures for its own textures, so this can only be missing memory
            this.recovery.onFailure(new IllegalStateException("OpenGL error 1282"), true, START);
            assertTrue(this.recovery.isWaiting(START));
            this.recovery.onSuccess();
            assertFalse(this.recovery.isWaiting(START));
        }
    }

    @Test
    void nothingHelpsWithoutTheGpu() {
        GpuDeviceLossException problem = new GpuDeviceLossException("VK_ERROR_DEVICE_LOST");
        assertSame(problem, assertThrows(GpuDeviceLossException.class, () -> this.recovery.onFailure(problem, false, START)));
        assertFalse(this.recovery.isConvertingOnCpu());
    }

}
