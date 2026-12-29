package de.keksuccino.persephone.media.video.decoder.frame;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class FramePoolTest {

    @Test
    void framesOfASequenceShareTheirMemory() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 128);
        VideoFrame wide = pool.acquire(640, 128, 3);
        assertSize(640, 128, wide);
        // Both sizes are part of the same video, so its frames get as large as both of them together
        VideoFrame tall = pool.acquire(128, 640, 3);
        assertSize(640, 640, tall);
        wide.release();
        tall.release();
        assertSame(tall, pool.acquire(300, 300, 3));
        assertNotSame(wide, pool.acquire(640, 128, 3));
    }

    /** Together, they would need 8192x8192 pixels, which is 7 times the memory of one of them. */
    @Test
    void largeWideAndTallFramesDoNotShareTheirMemory() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 64);
        assertSize(8192, 1088, pool.acquire(8192, 1088, 1));
        assertSize(1088, 8192, pool.acquire(1088, 8192, 1));
        assertSize(1088, 8192, pool.acquire(640, 360, 1));
    }

    @Test
    void framesOfTheSequenceBeforeDoNotChangeTheSizeOfTheNextOne() {
        FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 128);
        VideoFrame wide = pool.acquire(640, 128, 3);
        pool.startSequence();
        // Film grain can get added to an old picture after the next sequence started
        VideoFrame copy = pool.acquireLike(wide);
        assertSize(640, 128, copy);
        VideoFrame tall = pool.acquire(128, 640, 3);
        assertSize(128, 640, tall);
        copy.release();
        wide.release();
        assertSize(128, 640, pool.acquire(128, 640, 3));
        tall.release();
        assertSame(tall, pool.acquireLike(tall));
    }

    private static void assertSize(int width, int height, @NotNull VideoFrame frame) {
        assertEquals(width + "x" + height, frame.alignedWidth + "x" + frame.alignedHeight);
    }

}
