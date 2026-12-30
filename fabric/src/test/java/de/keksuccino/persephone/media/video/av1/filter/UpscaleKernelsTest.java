package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Compares the kernels of super resolution with plain code from section 7.16 of the specification.
 */
class UpscaleKernelsTest {

    /** The kernels may write so many bytes behind every row. */
    private static final int FREE_BYTES = 8;

    @Test
    void upscales8Bits() {
        compareWithReference(new ByteUpscaleKernels(), 8);
    }

    @Test
    void upscales10Bits() {
        compareWithReference(new ShortUpscaleKernels(10), 10);
    }

    @Test
    void upscales12Bits() {
        compareWithReference(new ShortUpscaleKernels(12), 12);
    }

    private static void compareWithReference(UpscaleKernels kernels, int bitDepth) {
        Random random = new Random(bitDepth);
        int max = (1 << bitDepth) - 1;
        // With this step, all pixels of a row have the same filter. One of 8 neighbor pixels gets the lowest or the highest sum that is possible
        for (int filter = 0; filter < UpscaleFilters.COUNT; filter++) {
            for (int sign = -1; sign <= 1; sign += 2) {
                int[] row = new int[48];
                for (int x = 0; x < row.length; x++) row[x] = ((UpscaleFilters.TAPS[(filter * 8) + (x & 7)] * sign) > 0) ? max : 0;
                compareRows(kernels, bitDepth, new int[][]{row}, row.length, filter << 8, 1 << 14, random);
            }
        }
        for (int round = 0; round < 2000; round++) {
            int width = 1 + random.nextInt(60);
            // The frame can get stretched to at most twice its width
            int step = (1 << 13) + random.nextInt((1 << 13) + 1);
            int[][] rows = new int[1 + random.nextInt(4)][width];
            int contrast = random.nextInt(3);
            for (int[] row : rows) Arrays.setAll(row, x -> (contrast == 0) ? random.nextInt(max + 1) : (contrast == 1) ? (random.nextBoolean() ? 0 : max) : ((max >> 1) + random.nextInt(4)));
            compareRows(kernels, bitDepth, rows, Math.max(1, (width << 14) / step), random.nextInt(1 << 14), step, random);
        }
    }

    private static void compareRows(UpscaleKernels kernels, int bitDepth, int[][] pixels, int targetWidth, int position, int step, Random random) {
        int bytes = (bitDepth > 8) ? 2 : 1;
        int width = pixels[0].length;
        int offset = 32 + random.nextInt(8);
        int stride = (bytes * Math.max(width, targetWidth)) + 32 + random.nextInt(8);
        byte[] source = new byte[offset + (pixels.length * stride) + 32];
        random.nextBytes(source);
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < width; x++) set(source, offset + (y * stride) + (x * bytes), bytes, pixels[y][x]);
        }
        byte[] target = random.nextBoolean() ? source : new byte[source.length];
        byte[] expected = target.clone();
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < targetWidth; x++) set(expected, offset + (y * stride) + (x * bytes), bytes, upscale(pixels[y], position + (x * step), bitDepth));
        }
        kernels.upscale(source, offset, stride, target, offset, stride, pixels.length, width, targetWidth, position, step);
        for (int y = 0; y < pixels.length; y++) {
            int end = offset + (y * stride) + (targetWidth * bytes);
            System.arraycopy(expected, end, target, end, FREE_BYTES);
        }
        assertArrayEquals(expected, target, () -> bitDepth + " bits, position " + position + ", step " + step + ", width " + width + " to " + targetWidth);
    }

    /** One pixel of the result. The position is one pixel larger than srcX of the specification, so the kernels never see negative ones. */
    private static int upscale(int @NotNull [] row, int position, int bitDepth) {
        int srcX = position - (1 << 14);
        int srcPx = srcX >> 14;
        int srcXSubpel = (srcX & ((1 << 14) - 1)) >> 8;
        int sum = 0;
        for (int k = 0; k < 8; k++) {
            sum += row[Math.max(0, Math.min(row.length - 1, srcPx + k - 3))] * UpscaleFilters.TAPS[(srcXSubpel * 8) + k];
        }
        return Math.max(0, Math.min((1 << bitDepth) - 1, (sum + 64) >> 7));
    }

    private static void set(byte[] target, int position, int bytes, int value) {
        target[position] = (byte) value;
        if (bytes == 2) target[position + 1] = (byte) (value >> 8);
    }

}
