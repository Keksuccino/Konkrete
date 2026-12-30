package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortBasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import java.util.Arrays;

/**
 * Predicts chroma from the luma pixels of the same block (UV_CFL_PRED, section 7.11.5 of the specification) for pixels with 10 and 12 bits. {@link ChromaFromLumaPredictor} does it for pixels with one byte,
 * and explains the idea. One object per thread, because it keeps the luma values of the current block for its second chroma plane.
 */
final class ShortChromaFromLumaPredictor {

    /** The largest chroma block has 32x32 pixels. That only exists in 4:4:4 video, with 4:2:0 it's 16x16. */
    private static final int MAX_SIZE = 32;
    private static final long BYTES = 0xFF * ShortLanes.LANES;
    /** Keeps the sums with the lower byte of the differences positive, it's 64 after the shift by 6. */
    private static final int LOW_BIAS = 64 << 6;

    /** The highest value of a pixel in every lane. */
    private final long maximum;
    /**
     * The luma value of every chroma pixel, one per lane. It's always 4 times the average luma, so up to 16380 with 12 bits, no matter how many luma pixels a chroma pixel has. The rows follow each other
     * without gaps.
     */
    private final long[] luma = new long[(MAX_SIZE * MAX_SIZE) / 4];
    /** lumaAvg: the average with 3 fractional bits, so twice the average of the values. */
    private int average;

    ShortChromaFromLumaPredictor(int bitDepth) {
        this.maximum = ((1 << bitDepth) - 1) * ShortLanes.LANES;
    }

    /**
     * Reads the luma pixels of a block, see {@link IntraKernels#loadLuma}.
     */
    void load(byte[] pixels, int offset, int stride, int shiftX, int shiftY, int width, int height, int availableWidth, int availableHeight) {
        long[] luma = this.luma;
        int rowLength = width >> 2;
        int availableLength = Math.min(availableWidth, width) >> 2;
        int rows = Math.min(availableHeight, height);
        // Without vertical subsampling, the same row counts twice
        int secondRow = (shiftY == 0) ? 0 : stride;
        // Two sums with 32 bits
        long rowSums = 0L;
        long sums = 0L;
        for (int y = 0; y < height; y++, offset += stride << shiftY) {
            int row = y * rowLength;
            if (y >= rows) {
                System.arraycopy(luma, row - rowLength, luma, row, rowLength);
            } else {
                rowSums = (shiftX == 0) ? loadRow(pixels, offset, luma, row, availableLength) : loadHalfRow(pixels, offset, offset + secondRow, luma, row, availableLength);
                if (availableLength < rowLength) {
                    long last = luma[row + availableLength - 1] >>> 48;
                    Arrays.fill(luma, row + availableLength, row + rowLength, last * ShortLanes.LANES);
                    rowSums += last * ((rowLength - availableLength) << 2);
                }
            }
            sums += rowSums;
        }
        int sum = (int) sums + (int) (sums >>> 32);
        int shift = Integer.numberOfTrailingZeros(width * height);
        this.average = ((sum << 1) + (1 << (shift - 1))) >> shift;
    }

    /**
     * Reads a row for chroma planes with the width of the luma plane.
     *
     * @return The sums of the even and the odd values, with 32 bits each.
     */
    private static long loadRow(byte[] pixels, int position, long[] luma, int row, int length) {
        long sums = 0L;
        for (int i = 0; i < length; i++) {
            long values = ShortLanes.getRow(pixels, position + (i << 3)) << 2;
            luma[row + i] = values;
            sums += addPairs(values);
        }
        return sums;
    }

    /**
     * Adds up pairs of pixels in two rows, for chroma planes with half the width of the luma plane. Returns the same as {@link #loadRow}.
     */
    private static long loadHalfRow(byte[] pixels, int upperPosition, int lowerPosition, long[] luma, int row, int length) {
        long sums = 0L;
        for (int i = 0; i < length; i++) {
            long left = addPairs(ShortLanes.getRow(pixels, upperPosition + (i << 4)) + ShortLanes.getRow(pixels, lowerPosition + (i << 4)));
            long right = addPairs(ShortLanes.getRow(pixels, upperPosition + (i << 4) + 8) + ShortLanes.getRow(pixels, lowerPosition + (i << 4) + 8));
            luma[row + i] = ((left | (left >>> 16)) & 0xFFFFFFFFL) | ((right | (right >>> 16)) << 32);
            sums += left + right;
        }
        return sums;
    }

    /** Adds the lanes 0 and 1, and the lanes 2 and 3. Both sums have 32 bits. */
    private static long addPairs(long lanes) {
        return (lanes & ShortLanes.EVEN_LANES) + ((lanes >>> 16) & ShortLanes.EVEN_LANES);
    }

    /**
     * Predicts a chroma block of the size of the last {@link #load}.<br><br>
     *
     * Every pixel is {@code dc + Round2Signed(alpha * difference, 6)}, where the difference to the average luma is between -32760 and 32760. The product has 20 bits, so the difference gets split into
     * {@code 256 * high + low}. 256 is a multiple of the 64 that the product gets divided by, so {@code 4 * alpha * high} is exact, and only {@code alpha * low} needs the shift and the rounding.
     *
     * @param alpha How much the chroma pixels change with the luma pixels, from -16 to 16 in units of 1/8 (CflAlphaU or CflAlphaV).
     * @param dc The DC prediction of the block.
     */
    void predict(byte[] target, int offset, int stride, int width, int height, int alpha, int dc) {
        if (alpha == 0) {
            ShortBasicIntraPredictor.fill(target, offset, stride, width, height, dc);
            return;
        }
        long[] luma = this.luma;
        long maximum = this.maximum;
        // Differences that aren't negative have the top bit
        long differenceBias = (0x8000 - this.average) * ShortLanes.LANES;
        long lowFactor = alpha;
        long highFactor = alpha << 2;
        // Round2Signed rounds away from 0, so products that aren't negative need 32 for that and negative ones 31. With a negative alpha, these are the ones with a negative difference.
        long sign = (alpha < 0) ? ShortLanes.LANES : 0L;
        long lowBias = (LOW_BIAS + 31) * ShortLanes.LANES;
        // The bias of the differences is 128 in their high part
        long base = ((0x8000 + dc) - (128 * (alpha << 2)) - (LOW_BIAS >> 6)) * ShortLanes.LANES;
        int index = 0;
        for (int y = 0; y < height; y++, offset += stride) {
            for (int x = 0; x < (width << 1); x += 8) {
                long difference = (luma[index++] << 1) + differenceBias;
                long rounding = ((difference >>> 15) & ShortLanes.LANES) ^ sign;
                long low = ((difference & BYTES) * lowFactor) + lowBias + rounding;
                long high = ((difference >>> 8) & BYTES) * highFactor;
                ShortLanes.setRow(target, offset + x, ShortLanes.clampRarely(high + ((low >>> 6) & (0x3FF * ShortLanes.LANES)) + base, maximum));
            }
        }
    }

}
