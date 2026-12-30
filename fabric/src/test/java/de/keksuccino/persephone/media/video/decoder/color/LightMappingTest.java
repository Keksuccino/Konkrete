package de.keksuccino.persephone.media.video.decoder.color;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LightMappingTest {

    private static final int UNSPECIFIED = VideoColors.UNSPECIFIED;
    private static final int PQ = ColorInfo.TRANSFER_PQ;
    private static final int BT_2020 = 9;
    /** RGB with 10 bits, so every plane is one channel. The order is green, blue, red. */
    private static final int IDENTITY = VideoColors.IDENTITY;
    private static final int MAX = 1023;

    /**
     * Normal videos have to stay with the fast conversion, also if their primaries are a bit different or wrong.
     */
    @Test
    void onlyVideosWithOtherColorsNeedIt() {
        for (int primaries : new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8, 22, 255}) assertNull(LightMapping.create(colors(primaries, 1, 1, HdrMetadata.UNKNOWN)));
        for (int primaries : new int[]{9, 11, 12}) assertNotNull(LightMapping.create(colors(primaries, 1, 1, HdrMetadata.UNKNOWN)));
        for (int matrix : new int[]{9, 10}) assertNotNull(LightMapping.create(colors(UNSPECIFIED, UNSPECIFIED, matrix, HdrMetadata.UNKNOWN)));
        for (int transfer : new int[]{16, 18}) assertNotNull(LightMapping.create(colors(1, transfer, 1, HdrMetadata.UNKNOWN)));
    }

    /**
     * Files often have wrong metadata. Normal brightness may not depend on it at all, and highlights only a bit.
     */
    @ParameterizedTest
    @CsvSource({"0, 0", "1000, 0", "4000, 0", "10000, 10000", "0, 1", "NaN, Infinity", "-5, 65535"})
    void metadataOnlyChangesHighlights(float displayPeak, float contentPeak) {
        int[] normal = convertGrays(HdrMetadata.UNKNOWN);
        int[] pixels = convertGrays(new HdrMetadata(displayPeak, contentPeak));
        for (int i = 0; i <= MAX; i++) {
            int expected = normal[i] & 0xFF;
            // 60 nits
            int tolerance = (i < 480) ? 0 : ((i < 620) ? 6 : 14);
            assertEquals(expected, pixels[i] & 0xFF, tolerance, "PQ " + i);
        }
    }

    @Test
    void thePeakOfTheVideoBecomesWhite() {
        // PQ values for 1000 and 4000 nits, rounded down
        assertEquals(0xFF, convertGrays(new HdrMetadata(1000.0F, 0.0F))[770] & 0xFF);
        assertTrue((convertGrays(new HdrMetadata(1000.0F, 0.0F))[720] & 0xFF) < 0xFF);
        assertTrue((convertGrays(new HdrMetadata(4000.0F, 0.0F))[770] & 0xFF) < 0xFF);
        assertEquals(0xFF, convertGrays(new HdrMetadata(4000.0F, 0.0F))[924] & 0xFF);
        // Nobody saw more than the screen could show
        assertTrue(Arrays.equals(convertGrays(new HdrMetadata(1000.0F, 4000.0F)), convertGrays(new HdrMetadata(1000.0F, 0.0F))));
    }

    /**
     * The 1000 nits of the screen in the wrong unit, and a brightest pixel that can't be true. Taking them seriously would turn everything above 400 nits into a white area.
     */
    @ParameterizedTest
    @CsvSource({"0.1, 0", "0, 1", "0.0001, 50", "NaN, -1"})
    void impossibleMetadataCountsAsUnknown(float displayPeak, float contentPeak) {
        assertArrayEquals(convertGrays(HdrMetadata.UNKNOWN), convertGrays(new HdrMetadata(displayPeak, contentPeak)));
        // The other value still counts
        assertArrayEquals(convertGrays(new HdrMetadata(4000.0F, 0.0F)), convertGrays(new HdrMetadata(4000.0F, contentPeak)));
    }

    @Test
    void brighterPixelsNeverGetDarker() {
        for (int transfer : new int[]{16, 18}) {
            int[] pixels = convert(colors(BT_2020, transfer, IDENTITY, HdrMetadata.UNKNOWN), new int[]{1, 1, 1});
            int last = 0;
            for (int pixel : pixels) {
                // Dithering changes the color by up to one step
                assertTrue((pixel & 0xFF) >= (last - 1));
                last = Math.max(last, pixel & 0xFF);
            }
            assertEquals(0xFF, last);
        }
    }

    /**
     * A lamp of one color that gets brighter. With every channel going through the curve on its own, orange would turn yellow.
     */
    @Test
    void highlightsKeepTheirHue() {
        for (int pixel : convertOrange()) {
            double red = Math.pow(((pixel >> 16) & 0xFF) / 255.0D, 2.4D);
            double green = Math.pow(((pixel >> 8) & 0xFF) / 255.0D, 2.4D);
            double blue = Math.pow((pixel & 0xFF) / 255.0D, 2.4D);
            // How far green is between blue and red. That's the hue
            assertEquals(1.0D / 3.0D, (green - blue) / (red - blue), 0.04D, Integer.toHexString(pixel));
        }
    }

    private static int[] convertOrange() {
        LightMapping mapping = LightMapping.create(colors(BT_2020, PQ, IDENTITY, HdrMetadata.UNKNOWN));
        double[] toVideo = ColorMatrices.invert(mapping.lightMatrix);
        int[] red = new int[60];
        int[] green = new int[60];
        int[] blue = new int[60];
        for (int i = 0; i < 60; i++) {
            // From 0.1 to 5 times white, which is the peak
            double light = 0.1D * Math.pow(50.0D, i / 59.0D);
            // Red has two times as much light as green, and four times as much as blue
            red[i] = findValue(mapping, light * (toVideo[0] + (toVideo[1] * 0.5D) + (toVideo[2] * 0.25D)));
            green[i] = findValue(mapping, light * (toVideo[3] + (toVideo[4] * 0.5D) + (toVideo[5] * 0.25D)));
            blue[i] = findValue(mapping, light * (toVideo[6] + (toVideo[7] * 0.5D) + (toVideo[8] * 0.25D)));
        }
        int[] pixels = new int[60];
        createConverter(mapping).convert(green, scale(blue), scale(red), 0, pixels, 0, 60);
        return pixels;
    }

    private static int findValue(LightMapping mapping, double light) {
        int value = 0;
        while ((value < MAX) && (mapping.toLight((value + 0.5D) / MAX) < light)) value++;
        return value;
    }

    private static int[] convertGrays(HdrMetadata metadata) {
        return convert(colors(BT_2020, PQ, IDENTITY, metadata), new int[]{1, 1, 1});
    }

    /**
     * Converts all values from 0 to 1023.
     *
     * @param planes 1 for every plane that gets the values, 0 for black.
     */
    private static int[] convert(VideoColors colors, int[] planes) {
        int[][] rows = new int[3][MAX + 1];
        for (int plane = 0; plane < 3; plane++) {
            for (int i = 0; i <= MAX; i++) rows[plane][i] = i * planes[plane];
        }
        int[] pixels = new int[MAX + 1];
        createConverter(LightMapping.create(colors)).convert(rows[0], scale(rows[1]), scale(rows[2]), 0, pixels, 0, MAX + 1);
        return pixels;
    }

    private static LightRowConverter createConverter(LightMapping mapping) {
        return new LightRowConverter(mapping, new float[]{0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 0, 0}, MAX);
    }

    private static int[] scale(int[] values) {
        return Arrays.stream(values).map(value -> value * PlaneRows.CHROMA_SCALE).toArray();
    }

    private static VideoColors colors(int primaries, int transferCharacteristics, int matrix, HdrMetadata metadata) {
        return new VideoColors(primaries, transferCharacteristics, matrix, true, false, ChromaPosition.UNSPECIFIED, metadata);
    }

}
