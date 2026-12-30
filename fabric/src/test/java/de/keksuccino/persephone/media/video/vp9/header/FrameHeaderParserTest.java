package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.vp9.KeyFrameHeader;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameHeaderParserTest {

    @Test
    void readsAllPixelFormats() throws Exception {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            for (int shifts = 0; shifts < 4; shifts++) {
                PixelFormat format = new PixelFormat(bitDepth, 3, shifts >> 1, shifts & 1);
                FrameHeader header = parse(new KeyFrameHeader().format(format));
                assertEquals(format, header.format);
                // Everything behind the format is only right if exactly its bits got read
                assertEquals(16, header.frameWidth);
                assertEquals(1, header.compressedHeaderSize);
            }
        }
    }

    @Test
    void rgbAlwaysHasTheFullRangeAndAllPixels() throws Exception {
        PixelFormat format = new PixelFormat(10, 3, 0, 0);
        FrameHeader header = parse(new KeyFrameHeader().format(format).colorSpace(KeyFrameHeader.RGB));
        assertEquals(format, header.format);
        assertEquals(VideoColors.IDENTITY, header.colors.matrixCoefficients());
        assertTrue(header.colors.fullRange());
        assertEquals(1, header.compressedHeaderSize);
    }

    @Test
    void formatsWithTheWrongProfileAreBroken() {
        assertBroken(new KeyFrameHeader().format(PixelFormat.YUV_420_8).profile(1));
        assertBroken(new KeyFrameHeader().format(new PixelFormat(10, 3, 1, 1)).profile(3));
        assertBroken(new KeyFrameHeader().colorSpace(KeyFrameHeader.RGB));
        assertBroken(new KeyFrameHeader().format(new PixelFormat(8, 3, 1, 0)).reserved());
    }

    /**
     * Damaged frames mostly have nonsense as their size. Only key frames can tell that a resolution isn't supported, because that's the end of the whole video.
     */
    @Test
    void framesInTheMiddleOfAVideoAreBrokenIfTheyAreTooLarge() {
        // Not a key frame, shown and not error resilient, then reset_frame_context, refresh_frame_flags, three reference frames, and a size of its own
        assertSame(Problem.BROKEN_DATA, getSizeProblem(new BitWriter().write(0b110, 3).write(0, 2).write(0, 8).write(0, 3 * 4).write(0, 3), 40000, 1080));
        assertSame(Problem.BROKEN_DATA, getSizeProblem(new BitWriter().write(0b110, 3).write(0, 2).write(0, 8).write(0, 3 * 4).write(0, 3), 8192, 4320));
        // An intra-only frame: not a key frame, hidden and not error resilient, then intra_only, reset_frame_context, the sync code and refresh_frame_flags
        assertSame(Problem.BROKEN_DATA, getSizeProblem(new BitWriter().write(0b100, 3).write(1, 1).write(0, 2).write(0x498342, 24).write(1, 8), 8192, 4320));
    }

    private static Problem getSizeProblem(BitWriter frame, int width, int height) {
        Vp9Frame reference = new FramePool<>(Vp9Frame::new, 64).acquire(64, 64, PixelFormat.YUV_420_8);
        reference.width = 4096;
        reference.height = 2160;
        Vp9Frame[] slots = new Vp9Frame[8];
        Arrays.fill(slots, reference);
        byte[] rest = frame.write(width - 1, 16).write(height - 1, 16).write(0, 32).write(0, 32).toBytes();
        // Frame marker, profile 0 and no show_existing_frame come first
        BitWriter header = new BitWriter().write(2, 2).write(0, 3);
        for (byte b : rest) header.write(b, 8);
        byte[] data = header.toBytes();
        return assertThrows(VideoFormatException.class, () -> new FrameHeaderParser().parse(data, 0, data.length, slots)).getProblem();
    }

    private static void assertBroken(KeyFrameHeader header) {
        assertSame(Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> parse(header)).getProblem());
    }

    private static FrameHeader parse(KeyFrameHeader header) throws VideoFormatException {
        byte[] data = header.toBytes();
        return new FrameHeaderParser().parse(data, 0, data.length, new Vp9Frame[8]);
    }

}
