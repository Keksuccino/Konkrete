package de.keksuccino.persephone.media.video.decoder.frame;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class FramePoolTest {

    @Test
    void framesOfASequenceShareTheirMemory() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 128);
        VideoFrame wide = pool.acquire(640, 128, PixelFormat.YUV_420_8);
        assertSize(640, 128, wide);
        // Both sizes are part of the same video, so its frames get as large as both of them together
        VideoFrame tall = pool.acquire(128, 640, PixelFormat.YUV_420_8);
        assertSize(640, 640, tall);
        wide.release();
        tall.release();
        assertSame(tall, pool.acquire(300, 300, PixelFormat.YUV_420_8));
        assertNotSame(wide, pool.acquire(640, 128, PixelFormat.YUV_420_8));
    }

    /** Together, they would need 8192x8192 pixels, which is 7 times the memory of one of them. */
    @Test
    void largeWideAndTallFramesDoNotShareTheirMemory() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 64);
        assertSize(8192, 1088, pool.acquire(8192, 1088, PixelFormat.MONOCHROME_8));
        assertSize(1088, 8192, pool.acquire(1088, 8192, PixelFormat.MONOCHROME_8));
        assertSize(1088, 8192, pool.acquire(640, 360, PixelFormat.MONOCHROME_8));
    }

    @Test
    void framesOfTheSequenceBeforeDoNotChangeTheSizeOfTheNextOne() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 128);
        VideoFrame wide = pool.acquire(640, 128, PixelFormat.YUV_420_8);
        pool.startSequence();
        VideoFrame tall = pool.acquire(128, 640, PixelFormat.YUV_420_8);
        assertSize(128, 640, tall);
        wide.release();
        assertSize(128, 640, pool.acquire(128, 640, PixelFormat.YUV_420_8));
        tall.release();
        assertSame(tall, pool.acquire(128, 640, PixelFormat.YUV_420_8));
    }

    /** That takes milliseconds for large frames, and the render thread would have to wait when it releases a picture. */
    @Test
    void newFramesGetAllocatedWithoutTheLock() {
        FramePool<VideoFrame> pool = new FramePool<>((owner, width, height, format) -> {
            assertFalse(Thread.holdsLock(owner));
            return new VideoFrame(owner, width, height, format);
        }, 128);
        assertSize(128, 128, pool.acquire(100, 100, PixelFormat.YUV_420_8));
    }

    private static void assertSize(int width, int height, @NotNull VideoFrame frame) {
        assertEquals(width + "x" + height, frame.alignedWidth + "x" + frame.alignedHeight);
    }

}
