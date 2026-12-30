package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Checks how many rows of its reference frames a block waits for. With too few of them, the picture only gets wrong if another thread is slow at the right moment, so tests that decode whole videos
 * can miss that.
 */
class ReferenceRowsTest {

    private static final int HEIGHT = 200;
    private static final int LAST_FRAME = 1;
    /** A reference frame with another size. */
    private static final int GOLDEN_FRAME = 2;

    /**
     * @param mvRow In units of 1/8 pixels.
     */
    @ParameterizedTest(name = "end {0}, motion vector {1}, part {2}: {3} rows")
    @CsvSource({
            // Whole pixels in both planes, and only in luma
            "64, 0, false, 64", "64, 16, false, 66", "64, 8, false, 73",
            // 4 rows of chroma more for the filter
            "64, 1, false, 72", "64, -1, false, 71",
            // The average of the parts can be between two pixels
            "64, 16, true, 74", "64, 0, true, 72",
            // Outside of the frame. The first chroma row belongs to two luma rows.
            "64, -8000, false, 2", "192, 8000, false, 200"
    })
    void rowsForTheFilterAreIncluded(int endRow, int mvRow, boolean isPart, int expected) {
        ReferenceRows rows = new ReferenceRows();
        rows.startTile(createFrame(false));
        assertEquals(expected, add(rows, LAST_FRAME, endRow, mvRow, isPart));
    }

    @Test
    void scaledFramesHaveToBeComplete() {
        ReferenceRows rows = new ReferenceRows();
        rows.startTile(createFrame(false));
        assertEquals(HEIGHT / 2, add(rows, GOLDEN_FRAME, 8, 0, false));
    }

    @Test
    void framesWithoutPixelsNeedNothing() {
        ReferenceRows rows = new ReferenceRows();
        rows.startTile(createFrame(true));
        assertEquals(0, add(rows, LAST_FRAME, 64, 1, false));
        assertEquals(0, add(rows, GOLDEN_FRAME, 64, 1, false));
    }

    private static int add(ReferenceRows rows, int refFrame, int endRow, int mvRow, boolean isPart) {
        RowCommands commands = new RowCommands(16);
        commands.start(3);
        rows.startSuperblock(commands, 2);
        rows.add(refFrame, endRow, BlockCommands.packMv(mvRow, 5), isPart);
        return commands.requiredRows[(2 * RowCommands.REFERENCES) + refFrame];
    }

    private static DecodingFrame createFrame(boolean parseOnly) {
        DecodingFrame frame = new DecodingFrame();
        frame.header = new FrameHeader();
        frame.header.frameWidth = 64;
        frame.header.frameHeight = HEIGHT;
        frame.parseOnly = parseOnly;
        FramePool<Vp9Frame> pool = new FramePool<>(Vp9Frame::new, 64);
        for (int i = 1; i < frame.references.length; i++) {
            Vp9Frame reference = pool.acquire(64, HEIGHT, PixelFormat.YUV_420_8);
            reference.width = 64;
            reference.height = (i == GOLDEN_FRAME) ? (HEIGHT / 2) : HEIGHT;
            frame.references[i] = reference;
        }
        frame.inter.prepare(frame);
        return frame;
    }

}
