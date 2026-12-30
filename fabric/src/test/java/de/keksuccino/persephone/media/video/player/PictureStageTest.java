package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PictureStageTest {

    /** The buffers are texts, and their length is their size. */
    private final PictureStage<String> stage = new PictureStage<>(String::length);
    /** The test has one reference to every frame until its end. */
    private final List<CountedFrame> frames = new ArrayList<>();
    private final DecodedPicture first = this.createPicture();
    private final DecodedPicture second = this.createPicture();
    private final DecodedPicture third = this.createPicture();

    private DecodedPicture createPicture() {
        CountedFrame frame = new FramePool<>(CountedFrame::new, 16).acquire(16, 16, PixelFormat.MONOCHROME_8);
        this.frames.add(frame);
        return new DecodedPicture(frame, 16, 16, 0L, VideoColors.UNKNOWN, null);
    }

    /**
     * No matter what happened to the pictures, all of their frames have to go back to the pool, and not too early.
     */
    @AfterEach
    void releasesAllFrames() {
        this.stage.clear();
        for (CountedFrame frame : this.frames) {
            assertFalse(frame.ended);
            frame.release();
            assertTrue(frame.ended);
        }
    }

    @Test
    void newerPicturesReplaceOlderOnes() {
        this.stage.add(this.first);
        this.stage.add(this.second);
        assertSame(this.second, this.stage.getPicture());
        this.stage.add("a");
        assertEquals("a", this.stage.getBuffer());
        assertNull(this.stage.getPicture());
        this.stage.add("b");
        assertEquals("b", this.stage.getBuffer());
        assertEquals("a", this.stage.takeFreeBuffer(1));
        assertFalse(this.stage.hasFreeBuffer());
    }

    /**
     * If writing a picture takes longer than it's visible, there is always a newer one when it's done. It still has to get shown, otherwise the video would stand still.
     */
    @Test
    void picturesWithoutPixelsWaitForOlderOnes() {
        this.startWriting(this.first);
        this.stage.add(this.second);
        assertNull(this.stage.getPicture());
        this.stage.finishWriting(this.first, "a");
        this.stage.add(this.third);
        assertSame(this.first, this.stage.getPicture());
        assertEquals("a", this.stage.getBuffer());
        this.takePicture();
        assertTrue(this.stage.finish());
        assertSame(this.third, this.stage.getPicture());
        assertNull(this.stage.getBuffer());
        this.takePicture();
        assertFalse(this.stage.finish());
    }

    @Test
    void writtenPicturesAreOutdatedIfANewerOneIsReady() {
        this.startWriting(this.first);
        this.stage.add(this.second);
        this.stage.add("new");
        this.stage.finishWriting(this.first, "old");
        assertEquals("new", this.stage.getBuffer());
        assertNull(this.stage.getPicture());
        assertEquals("old", this.stage.takeFreeBuffer(3));
        this.takePicture();
        assertFalse(this.stage.finish());
    }

    @Test
    void picturesComeBackAfterAProblem() {
        this.stage.add("a");
        this.stage.identify(this.first);
        // The picture of a buffer never changes
        this.stage.identify(this.second);
        this.stage.dropBuffer();
        assertTrue(this.stage.hasFreeBuffer());
        this.takePicture();
        this.stage.retry(this.first);
        assertSame(this.first, this.stage.getPicture());
        assertNull(this.stage.getBuffer());
        // With a newer one, nobody needs it anymore
        this.startWriting(this.first);
        this.stage.add(this.third);
        this.stage.finishWriting(this.first, "b");
        this.takePicture();
        this.stage.retry(this.first);
        assertSame(this.third, this.stage.getPicture());
    }

    @Test
    void findsBuffersBySize() {
        this.stage.addFreeBuffer("aa");
        this.stage.addFreeBuffer("b");
        this.stage.addFreeBuffer("cc");
        assertEquals("cc", this.stage.takeBufferForNewerPicture(2));
        assertEquals("b", this.stage.takeUselessBuffer(2));
        assertNull(this.stage.takeUselessBuffer(2));
        assertEquals("aa", this.stage.takeBufferForNewerPicture(2));
        // Without a free one, the next picture has to give its buffer away
        this.stage.add("dd");
        this.stage.identify(this.first);
        assertNull(this.stage.takeBufferForNewerPicture(1));
        assertEquals("dd", this.stage.takeBufferForNewerPicture(2));
        assertNull(this.stage.getBuffer());
        assertNull(this.stage.getPicture());
    }

    private void startWriting(DecodedPicture picture) {
        this.stage.add(picture);
        assertSame(picture, this.stage.getPicture());
        this.takePicture();
        this.stage.startWriting(picture);
    }

    /** Whoever takes the picture also takes over the reference of the stage. */
    private void takePicture() {
        DecodedPicture picture = this.stage.getPicture();
        this.stage.take();
        if (picture != null) picture.release();
    }

    private static final class CountedFrame extends VideoFrame {

        private boolean ended;

        private CountedFrame(FramePool<?> pool, int alignedWidth, int alignedHeight, PixelFormat format) {
            super(pool, alignedWidth, alignedHeight, format);
        }

        @Override
        protected void end() {
            this.ended = true;
        }

    }

}
