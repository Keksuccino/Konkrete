package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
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
        int pixel = create(new VideoColors(matrix, fullRange, false, false, false), 1, 1, 3, y, u, v).toArgb()[0];
        int expected = Integer.parseInt(color, 16);
        assertEquals(0xFF, pixel >>> 24);
        // The YUV values are rounded, so they never give exactly the same color
        for (int shift = 0; shift < 24; shift += 8) {
            assertEquals((expected >> shift) & 0xFF, (pixel >> shift) & 0xFF, 2.0D, Integer.toHexString(pixel));
        }
    }

    @Test
    void chromaPixelsBelongToFourPixelsInOddSizesToo() {
        DecodedPicture picture = create(new VideoColors(IDENTITY, true, false, false, false), 3, 3, 3, 0, 0, 0);
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 3; x++) picture.frame.planes[0][VideoFrame.ORIGIN + (y * picture.frame.strides[0]) + x] = (byte) ((y * 3) + x);
        }
        picture.frame.planes[1][VideoFrame.ORIGIN + picture.frame.strides[1] + 1] = 7;
        assertArrayEquals(new int[]{0xFF000000, 0xFF000100, 0xFF000200, 0xFF000300, 0xFF000400, 0xFF000500, 0xFF000600, 0xFF000700, 0xFF000807}, picture.toArgb());
    }

    @Test
    void monochromePicturesHaveNoChromaPlanes() {
        int[] pixels = create(new VideoColors(UNSPECIFIED, true, true, false, false), 2, 2, 1, 90).toArgb();
        assertArrayEquals(new int[]{0xFF5A5A5A, 0xFF5A5A5A, 0xFF5A5A5A, 0xFF5A5A5A}, pixels);
    }

    @Test
    void matrixOfTheFileOnlyCountsIfTheVideoDataHasNone() {
        VideoColors unknown = new VideoColors(UNSPECIFIED, true, false, true, false);
        VideoColors known = new VideoColors(BT_709, true, false, true, false);
        assertEquals(new VideoColors(BT_601, true, false, true, false), unknown.withMatrixFrom(file(BT_601)));
        assertEquals(known, known.withMatrixFrom(file(BT_601)));
        assertEquals(unknown, unknown.withMatrixFrom(file(UNSPECIFIED)));
        // RGB is impossible with this kind of pixels
        assertEquals(unknown, unknown.withMatrixFrom(file(IDENTITY)));
    }

    private static ColorInfo file(int matrix) {
        return new ColorInfo(UNSPECIFIED, UNSPECIFIED, matrix, 0, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
    }

    private static DecodedPicture create(VideoColors colors, int width, int height, int planes, int... values) {
        VideoFrame frame = new FramePool<>(VideoFrame::new, 128).acquire(width, height, planes);
        for (int plane = 0; plane < planes; plane++) Arrays.fill(frame.planes[plane], (byte) values[plane]);
        return new DecodedPicture(frame, width, height, 0L, colors);
    }

}
