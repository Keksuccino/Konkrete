package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.decoder.color.LightMapping;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class VideoColorConversionTest {

    private static final int BT_709 = 1;
    private static final int BT_2020 = 9;

    /**
     * The numbers in the textures depend on the bit depth, but the shader has to get the same colors out of them.
     */
    @ParameterizedTest
    @CsvSource({"8, 200, 90, 160", "10, 800, 360, 640", "12, 3200, 1440, 2560"})
    void readsTheSameColorsFromAllTextures(int bitDepth, int y, int u, int v) {
        PixelFormat format = new PixelFormat(bitDepth, 3, 1, 1);
        VideoColors colors = colors(BT_709, BT_709, BT_709, false, ChromaPosition.UNSPECIFIED);
        float[] info = VideoColorConversion.create(colors, null, format, 640, 480);
        float[] matrix = YuvMatrix.create(colors, 8, 640, 480);
        for (int row = 0; row < 12; row += 4) {
            double expected = ((matrix[row] * 200) + (matrix[row + 1] * 90) + (matrix[row + 2] * 160)) / 255.0D + matrix[row + 3];
            assertEquals(expected, (info[row] * read(bitDepth, y)) + (info[row + 1] * read(bitDepth, u)) + (info[row + 2] * read(bitDepth, v)) + info[row + 3], 1.0E-5D);
        }
    }

    /**
     * What the shader gets when it reads a pixel.
     */
    private static double read(int bitDepth, int pixel) {
        return (bitDepth == 8) ? (pixel / 255.0D) : ((pixel / 1024.0D) + HalfFloatPixels.getZero(bitDepth));
    }

    /**
     * The first chroma pixel belongs to the left column of its luma pixels, and vertically between both rows, or to the upper row when it's at the top left. Smaller shifts have as many chroma pixels as luma pixels in
     * that direction. The center of the first luma pixel is (0.5, 0.5).
     */
    @ParameterizedTest
    @CsvSource({"LEFT, 1, 1, 0.5, 1.0", "TOP_LEFT, 1, 1, 0.5, 0.5", "CENTER, 1, 1, 1.0, 1.0", "TOP, 1, 1, 1.0, 0.5", "LEFT, 1, 0, 0.5, 0.5", "CENTER, 0, 1, 0.5, 1.0", "CENTER, 0, 0, 0.5, 0.5"})
    void samplesChromaAtItsPosition(ChromaPosition position, int shiftX, int shiftY, double x, double y) {
        // Odd sizes have one more chroma pixel than the half: 4x3 chroma pixels for 7x5 luma pixels
        PixelFormat format = new PixelFormat(8, 3, shiftX, shiftY);
        float[] info = VideoColorConversion.create(colors(BT_709, BT_709, BT_709, false, position), null, format, 7, 5);
        double[] firstPixel = {0.5D / format.planeWidth(1, 7), 0.5D / format.planeHeight(1, 5)};
        assertArrayEquals(firstPixel, new double[]{(x * info[12]) + info[14], (y * info[13]) + info[15]}, 1.0E-6D);
        // The next one is one or two luma pixels away
        assertEquals(3.0D * firstPixel[0], ((x + (1 << shiftX)) * info[12]) + info[14], 1.0E-6D);
        assertEquals(3.0D * firstPixel[1], ((y + (1 << shiftY)) * info[13]) + info[15], 1.0E-6D);
    }

    @Test
    void everyVideoGetsTheCheapestShaderThatIsRight() {
        assertSame(VideoShader.PLAIN, choose(8, BT_709, BT_709, BT_709));
        assertSame(VideoShader.PLAIN, choose(8, VideoColors.UNSPECIFIED, VideoColors.UNSPECIFIED, VideoColors.UNSPECIFIED));
        assertSame(VideoShader.DITHERED, choose(10, BT_709, BT_709, BT_709));
        assertSame(VideoShader.WIDE_GAMUT, choose(8, BT_2020, BT_709, BT_2020));
        assertSame(VideoShader.CONSTANT_LUMINANCE, choose(10, BT_2020, BT_709, ColorInfo.MATRIX_BT_2020_CONSTANT));
        assertSame(VideoShader.PQ, choose(10, BT_2020, ColorInfo.TRANSFER_PQ, BT_2020));
        assertSame(VideoShader.HLG, choose(10, BT_2020, ColorInfo.TRANSFER_HLG, BT_2020));
    }

    private static VideoShader choose(int bitDepth, int primaries, int transferCharacteristics, int matrix) {
        return VideoShader.choose(LightMapping.create(colors(primaries, transferCharacteristics, matrix, false, ChromaPosition.UNSPECIFIED)), new PixelFormat(bitDepth, 3, 1, 1));
    }

    @NotNull
    private static VideoColors colors(int primaries, int transferCharacteristics, int matrix, boolean fullRange, ChromaPosition position) {
        return new VideoColors(primaries, transferCharacteristics, matrix, fullRange, false, position, HdrMetadata.UNKNOWN);
    }

}
