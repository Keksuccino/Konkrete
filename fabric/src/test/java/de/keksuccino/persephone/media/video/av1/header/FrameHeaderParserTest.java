package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FrameHeaderParserTest {

    /** Encoders write sizes into the sequence header that no frame ever has. */
    @Test
    void onlyTheSizeOfRealFramesHasALimit() throws Exception {
        FrameHeader header = parse(Av1Constants.KEY_FRAME, 176, 144);
        assertEquals(176, header.upscaledWidth);
        assertEquals(144, header.frameHeight);
    }

    /** The video can't be played if its key frames are too large. A single other frame with such a size is only a broken one. */
    @Test
    void hugeFramesGetRefused() {
        assertSame(Problem.RESOLUTION, assertThrows(VideoFormatException.class, () -> parse(Av1Constants.KEY_FRAME, 65536, 65536)).getProblem());
        assertSame(Problem.RESOLUTION, assertThrows(VideoFormatException.class, () -> parse(Av1Constants.KEY_FRAME, 65536, 16)).getProblem());
        assertSame(Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> parse(Av1Constants.INTRA_ONLY_FRAME, 65536, 65536)).getProblem());
    }

    /**
     * Parses the header of a frame in a video with the largest size that a sequence header can have.
     */
    private static FrameHeader parse(int frameType, int width, int height) throws VideoFormatException {
        SequenceHeader sequence = new SequenceHeader();
        sequence.frameWidthBitsMinus1 = 15;
        sequence.frameHeightBitsMinus1 = 15;
        sequence.maxFrameWidthMinus1 = 65535;
        sequence.maxFrameHeightMinus1 = 65535;
        sequence.bitDepth = 8;
        sequence.numPlanes = 3;
        sequence.subsamplingX = 1;
        sequence.subsamplingY = 1;
        BitWriter bits = new BitWriter();
        // No existing frame, the type, and show_frame
        bits.write(0, 1).write(frameType, 2).write(1, 1);
        // Shown key frames have no error_resilient_mode
        if (frameType != Av1Constants.KEY_FRAME) bits.write(0, 1);
        // CDF updates and frame_size_override_flag
        bits.write(0b01, 2);
        // refresh_frame_flags
        if (frameType != Av1Constants.KEY_FRAME) bits.write(1, 8);
        bits.write(width - 1, 16).write(height - 1, 16);
        // Zeros are fine for everything else
        bits.write(0, 32).write(0, 32).write(0, 32);
        byte[] data = bits.toBytes();
        return new FrameHeaderParser().parse(data, 0, data.length, sequence, new FrameHeader[8], 0, 0);
    }

}
