package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecodedPictureTest {

    private static final int BT_709 = 1;
    private static final int UNSPECIFIED = VideoColors.UNSPECIFIED;
    private static final int IDENTITY = VideoColors.IDENTITY;
    private static final int BT_2020 = 9;
    private static final int PQ = 16;
    private static final int HLG = 18;
    private static final int[] BIT_DEPTHS = {8, 10, 12};
    private static final int[][] COLORS = {{0, 0, 0}, {255, 255, 255}, {255, 0, 0}, {0, 255, 0}, {0, 0, 255}, {200, 100, 50}, {30, 60, 90}};

    /**
     * Calculates the YUV pixels with the formulas of ITU-T H.273, so the picture has to give back the same colors.
     */
    @ParameterizedTest
    @CsvSource({"1, 0.2126, 0.0722", "4, 0.30, 0.11", "5, 0.299, 0.114", "6, 0.299, 0.114", "7, 0.212, 0.087", "9, 0.2627, 0.0593", "2, 0.299, 0.114"})
    void convertsColorsOfAllMatrices(int matrix, double redWeight, double blueWeight) {
        for (int bitDepth : BIT_DEPTHS) {
            int unit = 1 << (bitDepth - 8);
            int max = (1 << bitDepth) - 1;
            for (boolean fullRange : new boolean[]{false, true}) {
                VideoColors colors = colors(BT_709, UNSPECIFIED, matrix, fullRange);
                for (int[] color : COLORS) {
                    double y = ((redWeight * color[0]) + ((1.0D - redWeight - blueWeight) * color[1]) + (blueWeight * color[2])) / 255.0D;
                    double u = ((color[2] / 255.0D) - y) / (2.0D * (1.0D - blueWeight));
                    double v = ((color[0] / 255.0D) - y) / (2.0D * (1.0D - redWeight));
                    double[] yuv = fullRange ? new double[]{y * max, (u * max) + (128 * unit), (v * max) + (128 * unit)} : new double[]{((219 * y) + 16) * unit, ((224 * u) + 128) * unit, ((224 * v) + 128) * unit};
                    // With 8 bits, rounding the YUV values changes the colors a bit
                    assertColor(color, convert(colors, bitDepth, yuv), (bitDepth == 8) ? 2 : 1);
                }
            }
        }
    }

    @Test
    void convertsRgbAndYcgcoVideos() {
        for (int bitDepth : BIT_DEPTHS) {
            int max = (1 << bitDepth) - 1;
            for (int[] color : COLORS) {
                double[] rgb = IntStream.of(color).mapToDouble(value -> (value * max) / 255.0D).toArray();
                assertColor(color, convert(colors(BT_709, UNSPECIFIED, IDENTITY, true), bitDepth, rgb[1], rgb[2], rgb[0]), 1);
                double middle = 1 << (bitDepth - 1);
                assertColor(color, convert(colors(BT_709, UNSPECIFIED, 8, true), bitDepth, (rgb[1] / 2) + ((rgb[0] + rgb[2]) / 4), (rgb[1] / 2) - ((rgb[0] + rgb[2]) / 4) + middle, ((rgb[0] - rgb[2]) / 2) + middle), 2);
            }
        }
        // All planes have the range of luma, and values outside of it get clamped
        assertColor(new int[]{0, 0, 255}, convert(colors(BT_709, UNSPECIFIED, IDENTITY, false), 8, 0, 255, 16), 0);
    }

    /**
     * The expected values are calculated with exact formulas outside of Java. White of paper has 203 nits, and the video goes up to 1000 nits.
     */
    @ParameterizedTest
    @CsvSource({
            "64, 512, 512, 0, 0, 0", "195, 512, 512, 28, 28, 28", "327, 512, 512, 73, 73, 73", "465, 512, 512, 153, 153, 153", "573, 512, 512, 226, 226, 226", "657, 512, 512, 247, 247, 247",
            "723, 512, 512, 255, 255, 255", "940, 512, 512, 255, 255, 255",
            // Skin with 90 nits, pure red of BT.709 with 100 nits, pure green of P3 with 400 nits, a blue lamp with 900 nits
            "473, 495, 531, 195, 147, 131", "341, 446, 601, 188, 21, 21", "574, 365, 453, 30, 244, 34", "537, 602, 502, 120, 141, 254"
    })
    void convertsHdrVideosForNormalScreens(int y, int u, int v, int red, int green, int blue) {
        assertColor(new int[]{red, green, blue}, convert(colors(BT_2020, PQ, BT_2020, false), 10, y, u, v), 1);
        // Files often only tell that it's HDR
        assertColor(new int[]{red, green, blue}, convert(colors(UNSPECIFIED, PQ, UNSPECIFIED, false), 10, y, u, v), 1);
    }

    /**
     * A test card for HLG has its white at 75 %, which is the same brightness as the 203 nits of PQ. Gray at 38 % is the 26 nits of a gray card (BT.2408, table 1).
     */
    @Test
    void hlgHasTheSameBrightnessAsPq() {
        VideoColors hlg = colors(BT_2020, HLG, BT_2020, false);
        assertColor(new int[]{226, 226, 226}, convert(hlg, 10, 64 + (0.75D * 876), 512, 512), 1);
        assertColor(new int[]{108, 108, 108}, convert(hlg, 10, 64 + (0.38D * 876), 512, 512), 2);
        assertColor(new int[]{255, 255, 255}, convert(hlg, 10, 940, 512, 512), 0);
    }

    @Test
    void wideGamutKeepsGraysAndColorsOfNormalScreens() {
        for (int matrix : new int[]{BT_2020, 10}) {
            for (int gray = 0; gray <= 1020; gray += 60) {
                int expected = Math.round(gray * 255 / 1023.0F);
                assertColor(new int[]{expected, expected, expected}, convert(colors(BT_2020, BT_709, matrix, true), 10, gray, 512, 512), 1);
            }
        }
        // Orange (200, 120, 40) of a normal screen, as BT.2020 with a gamma of 2.4
        assertColor(new int[]{200, 120, 40}, convert(colors(BT_2020, BT_709, BT_2020, true), 12, toBt2020(200, 120, 40)), 1);
    }

    private static double[] toBt2020(int red, int green, int blue) {
        double r = Math.pow(red / 255.0D, 2.4D);
        double g = Math.pow(green / 255.0D, 2.4D);
        double b = Math.pow(blue / 255.0D, 2.4D);
        // From table 4 of ITU-R BT.2087
        double wideRed = Math.pow((0.6274D * r) + (0.3293D * g) + (0.0433D * b), 1 / 2.4D);
        double wideGreen = Math.pow((0.0691D * r) + (0.9195D * g) + (0.0114D * b), 1 / 2.4D);
        double wideBlue = Math.pow((0.0164D * r) + (0.0880D * g) + (0.8956D * b), 1 / 2.4D);
        double y = (0.2627D * wideRed) + (0.6780D * wideGreen) + (0.0593D * wideBlue);
        return new double[]{y * 4095, (((wideBlue - y) / 1.8814D) * 4095) + 2048, (((wideRed - y) / 1.4746D) * 4095) + 2048};
    }

    /**
     * The first chroma pixel has 0, the others 160. RGB video shows the planes without any other calculation.
     */
    @ParameterizedTest
    @CsvSource({
            "LEFT, 1, 1, 0 80 160 160 160, 0 40 120", "TOP_LEFT, 1, 1, 0 80 160 160 160, 0 80 160", "CENTER, 1, 1, 0 40 120 160 160, 0 40 120", "TOP, 1, 1, 0 40 120 160 160, 0 80 160",
            "UNSPECIFIED, 1, 0, 0 80 160 160 160, 0 160 160", "UNSPECIFIED, 0, 1, 0 160 160 160 160, 0 40 120", "CENTER, 0, 0, 0 160 160 160 160, 0 160 160"
    })
    void mixesChromaPixelsAtTheirPosition(ChromaPosition position, int shiftX, int shiftY, String firstRow, String firstColumn) {
        PixelFormat format = new PixelFormat(8, 3, shiftX, shiftY);
        VideoFrame frame = new FramePool<>(VideoFrame::new, 128).acquire(5, 3, format);
        for (int y = 0; y < format.planeHeight(1, 3); y++) {
            for (int x = 0; x < format.planeWidth(1, 5); x++) setPixel(frame, 1, x, y, ((x == 0) && (y == 0)) ? 0 : 160);
        }
        int[] pixels = new DecodedPicture(frame, 5, 3, 0L, new VideoColors(BT_709, BT_709, IDENTITY, true, false, position, HdrMetadata.UNKNOWN), null).toArgb();
        assertArrayEquals(numbers(firstRow), IntStream.range(0, 5).map(x -> pixels[x] & 0xFF).toArray());
        assertArrayEquals(numbers(firstColumn), IntStream.range(0, 3).map(y -> pixels[y * 5] & 0xFF).toArray());
    }

    /**
     * Without dithering, 4 different 10-bit values would give the same color, which is visible as steps.
     */
    @Test
    void ditheringKeepsTheAverageOfTenBits() {
        for (int value = 500; value < 508; value++) {
            int[] pixels = create(colors(BT_709, UNSPECIFIED, BT_709, true), new PixelFormat(10, 1, 1, 1), 64, 64, value).toArgb();
            double average = IntStream.of(pixels).map(pixel -> pixel & 0xFF).average().orElseThrow();
            assertEquals(value * 255 / 1023.0D, average, 0.02D);
        }
        int[] black = create(colors(BT_709, UNSPECIFIED, BT_709, false), new PixelFormat(10, 1, 1, 1), 64, 64, 64).toArgb();
        assertTrue(IntStream.of(black).allMatch(pixel -> pixel == 0xFF000000));
    }

    @Test
    void convertsLargePicturesCompletely() {
        PixelFormat format = PixelFormat.MONOCHROME_8;
        VideoFrame frame = new FramePool<>(VideoFrame::new, 128).acquire(3, 200, format);
        for (int y = 0; y < 200; y++) {
            for (int x = 0; x < 3; x++) setPixel(frame, 0, x, y, y + x);
        }
        int[] pixels = new DecodedPicture(frame, 3, 200, 0L, new VideoColors(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, true, true, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN), null).toArgb();
        assertArrayEquals(IntStream.range(0, 600).map(i -> 0xFF000000 | (((i / 3) + (i % 3)) * 0x010101)).toArray(), pixels);
    }

    /**
     * The frame has to stay as it is, because the decoder still uses it. So everything that shows the picture has to add the grain, every time in the same way.
     */
    @Test
    void addsTheSameFilmGrainEveryTime() {
        for (int bitDepth : BIT_DEPTHS) {
            PixelFormat format = new PixelFormat(bitDepth, 3, 1, 1);
            int gray = 1 << (bitDepth - 1);
            DecodedPicture clean = create(colors(BT_709, BT_709, BT_709, true), format, 75, 67, gray, gray, gray);
            DecodedPicture picture = new DecodedPicture(clean.frame, clean.width, clean.height, 0L, clean.colors, createGrain());
            assertFalse(Arrays.equals(clean.toArgb(), picture.toArgb()));
            assertArrayEquals(picture.toArgb(), picture.toArgb());
            // Whoever copies the planes gets a picture that looks the same without the grain parameters
            VideoFrame copy = new FramePool<>(VideoFrame::new, 128).acquire(75, 67, format);
            for (int plane = 0; plane < 3; plane++) {
                byte[] pixels = picture.copyPlane(plane);
                int rowBytes = format.planeWidth(plane, 75) << format.pixelShift();
                assertEquals(rowBytes * format.planeHeight(plane, 67), pixels.length);
                for (int y = 0; y < format.planeHeight(plane, 67); y++) System.arraycopy(pixels, y * rowBytes, copy.planes[plane], VideoFrame.ORIGIN + (y * copy.strides[plane]), rowBytes);
                assertEquals(gray, clean.frame.getPixel(plane, 20, 20));
            }
            assertArrayEquals(picture.toArgb(), new DecodedPicture(copy, 75, 67, 0L, clean.colors, null).toArgb());
        }
    }

    private static FilmGrainParams createGrain() {
        FilmGrainParams grain = new FilmGrainParams();
        grain.applyGrain = true;
        grain.grainSeed = 99;
        grain.numYPoints = 1;
        grain.pointYScaling[0] = 150;
        grain.chromaScalingFromLuma = true;
        grain.grainScaling = 10;
        grain.arCoeffShift = 6;
        return grain;
    }

    private static int[] numbers(String text) {
        return Arrays.stream(text.split(" ")).mapToInt(Integer::parseInt).toArray();
    }

    @NotNull
    private static VideoColors colors(int primaries, int transferCharacteristics, int matrix, boolean fullRange) {
        return new VideoColors(primaries, transferCharacteristics, matrix, fullRange, false, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
    }

    private static int convert(VideoColors colors, int bitDepth, double... yuv) {
        int max = (1 << bitDepth) - 1;
        int[] values = Arrays.stream(yuv).mapToInt(value -> (int) Math.max(0, Math.min(max, Math.round(value)))).toArray();
        return create(colors, new PixelFormat(bitDepth, 3, 0, 0), 1, 1, values).toArgb()[0];
    }

    private static void assertColor(int[] expected, int pixel, int tolerance) {
        assertEquals(0xFF, pixel >>> 24);
        for (int i = 0; i < 3; i++) assertEquals(expected[i], (pixel >> (16 - (8 * i))) & 0xFF, tolerance, Integer.toHexString(pixel));
    }

    private static DecodedPicture create(VideoColors colors, PixelFormat format, int width, int height, int... values) {
        VideoFrame frame = new FramePool<>(VideoFrame::new, 128).acquire(width, height, format);
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            for (int y = 0; y < format.planeHeight(plane, height); y++) {
                for (int x = 0; x < format.planeWidth(plane, width); x++) setPixel(frame, plane, x, y, values[plane]);
            }
        }
        VideoColors pictureColors = (format.numPlanes() == 1) ? new VideoColors(colors.primaries(), colors.transferCharacteristics(), colors.matrixCoefficients(), colors.fullRange(), true, colors.chromaPosition(), colors.hdrMetadata()) : colors;
        return new DecodedPicture(frame, width, height, 0L, pictureColors, null);
    }

    private static void setPixel(VideoFrame frame, int plane, int x, int y, int value) {
        int index = VideoFrame.ORIGIN + (y * frame.strides[plane]) + (x << frame.format.pixelShift());
        frame.planes[plane][index] = (byte) value;
        if (frame.format.pixelShift() == 1) frame.planes[plane][index + 1] = (byte) (value >> 8);
    }

}
