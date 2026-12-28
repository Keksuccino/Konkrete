package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.Av1FramePool;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class DecodedPictureTest {

    private static final int BT_709 = 1;
    private static final int UNSPECIFIED = 2;
    private static final int BT_601 = 6;
    private static final int IDENTITY = 0;

    @ParameterizedTest
    @CsvSource({
            BT_709 + ", false, 16, 128, 128, 000000", BT_709 + ", false, 235, 128, 128, FFFFFF", BT_709 + ", false, 63, 102, 240, FF0000", BT_709 + ", false, 32, 240, 118, 0000FF",
            BT_601 + ", false, 81, 90, 240, FF0000", BT_601 + ", false, 41, 240, 110, 0000FF", BT_601 + ", true, 76, 85, 255, FF0000",
            // Small videos without color information use BT.601
            UNSPECIFIED + ", false, 81, 90, 240, FF0000",
            // The planes are green, blue and red. Values outside of the limited range get clamped.
            IDENTITY + ", true, 10, 20, 30, 1E0A14", IDENTITY + ", false, 0, 255, 16, 0000FF"
    })
    void convertsColors(int matrix, boolean fullRange, int y, int u, int v, String color) {
        SequenceHeader sequence = new SequenceHeader();
        sequence.matrixCoefficients = matrix;
        sequence.fullColorRange = fullRange;
        int pixel = create(sequence, 1, 1, 3, y, u, v).toArgb()[0];
        int expected = Integer.parseInt(color, 16);
        assertEquals(0xFF, pixel >>> 24);
        // The YUV values are rounded, so they never give exactly the same color
        for (int shift = 0; shift < 24; shift += 8) {
            assertEquals((expected >> shift) & 0xFF, (pixel >> shift) & 0xFF, 2.0D, Integer.toHexString(pixel));
        }
    }

    @Test
    void chromaPixelsBelongToFourPixelsInOddSizesToo() {
        SequenceHeader sequence = new SequenceHeader();
        sequence.matrixCoefficients = IDENTITY;
        sequence.fullColorRange = true;
        DecodedPicture picture = create(sequence, 3, 3, 3, 0, 0, 0);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) picture.frame.planes[0][Av1Frame.ORIGIN + (y * picture.frame.strides[0]) + x] = (byte) ((y * 3) + x);
        }
        picture.frame.planes[1][Av1Frame.ORIGIN + picture.frame.strides[1] + 1] = 7;
        assertArrayEquals(new int[]{0xFF000000, 0xFF000100, 0xFF000200, 0xFF000300, 0xFF000400, 0xFF000500, 0xFF000600, 0xFF000700, 0xFF000807}, picture.toArgb());
    }

    @Test
    void monochromePicturesHaveNoChromaPlanes() {
        SequenceHeader sequence = new SequenceHeader();
        sequence.monoChrome = true;
        sequence.fullColorRange = true;
        int[] pixels = create(sequence, 2, 2, 1, 90).toArgb();
        assertArrayEquals(new int[]{0xFF5A5A5A, 0xFF5A5A5A, 0xFF5A5A5A, 0xFF5A5A5A}, pixels);
    }

    private static DecodedPicture create(SequenceHeader sequence, int width, int height, int planes, int... values) {
        Av1Frame frame = new Av1FramePool().acquire(width, height, planes);
        for (int plane = 0; plane < planes; plane++) Arrays.fill(frame.planes[plane], (byte) values[plane]);
        return new DecodedPicture(frame, width, height, 0L, sequence);
    }

}
