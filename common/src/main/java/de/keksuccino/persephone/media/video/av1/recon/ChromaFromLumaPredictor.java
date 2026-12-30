package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import java.util.Arrays;

/**
 * Predicts chroma from the luma pixels of the same block (UV_CFL_PRED, section 7.11.5 of the specification). Every chroma pixel is
 * {@code dc + alpha * (luma of the pixel - average luma of the block)}. So the block has the color of its DC prediction and the structure of the luma block. One object per
 * thread, because it keeps the luma values of the current block for its second chroma plane.
 */
final class ChromaFromLumaPredictor {

    /** The largest chroma block has 32x32 pixels. That only exists in 4:4:4 video, with 4:2:0 it's 16x16. */
    private static final int MAX_SIZE = 32;
    /** How many longs with sums can get added up before a lane could overflow: 64 times 1020 is 65280. */
    private static final int MAX_ADDITIONS = 64;

    /**
     * The luma value of every chroma pixel, one per lane and in their normal order. It's always 4 times the average luma, so 0 to 1020, no matter how many luma pixels a chroma pixel has. The rows
     * follow each other without gaps.
     */
    private final long[] luma = new long[(MAX_SIZE * MAX_SIZE) / 4];
    /** lumaAvg: the average with 3 fractional bits, so twice the average of the values. */
    private int average;

    /**
     * Reads the luma pixels of a block. The sizes are in chroma pixels.
     *
     * @param shiftX 1 if a chroma pixel is as wide as two luma pixels, otherwise 0.
     * @param shiftY 1 if a chroma pixel is as high as two luma pixels, otherwise 0.
     * @param availableWidth How much of the width has luma pixels, a multiple of 4. The last ones get repeated for the rest. It may be larger than the width.
     */
    void load(byte[] pixels, int offset, int stride, int shiftX, int shiftY, int width, int height, int availableWidth, int availableHeight) {
        long[] luma = this.luma;
        int rowLength = width >> 2;
        int availableLength = Math.min(availableWidth, width) >> 2;
        int rows = Math.min(availableHeight, height);
        for (int y = 0; y < rows; y++) {
            int row = y * rowLength;
            int position = offset + (y * (stride << shiftY));
            if (shiftX == 0) {
                loadRow(pixels, position, luma, row, availableLength);
            } else {
                // Without vertical subsampling, the same row counts twice
                loadHalfRow(pixels, position, position + ((shiftY == 0) ? 0 : stride), luma, row, availableLength);
            }
            if (availableLength < rowLength) Arrays.fill(luma, row + availableLength, row + rowLength, (luma[row + availableLength - 1] >>> 48) * IntraLanes.LANES);
        }
        for (int row = rows * rowLength; row < (height * rowLength); row++) {
            luma[row] = luma[row - rowLength];
        }
        int sum = 0;
        for (int start = 0; start < (height * rowLength); start += MAX_ADDITIONS) {
            sum += sum(luma, start, Math.min(start + MAX_ADDITIONS, height * rowLength));
        }
        int shift = Integer.numberOfTrailingZeros(width * height);
        this.average = ((sum << 1) + (1 << (shift - 1))) >> shift;
    }

    /** Reads a row for chroma planes with the width of the luma plane. */
    private static void loadRow(byte[] pixels, int position, long[] luma, int row, int length) {
        for (int i = 0; i < length; i++) {
            luma[row + i] = IntraLanes.spread(IntraLanes.getInt(pixels, position + (i << 2))) << 2;
        }
    }

    /** Adds up pairs of pixels in two rows, for chroma planes with half the width of the luma plane. */
    private static void loadHalfRow(byte[] pixels, int upperPosition, int lowerPosition, long[] luma, int row, int length) {
        for (int i = 0; i < length; i++) {
            long upper = IntraLanes.getLong(pixels, upperPosition + (i << 3));
            long lower = IntraLanes.getLong(pixels, lowerPosition + (i << 3));
            luma[row + i] = (upper & IntraLanes.EVEN) + ((upper >>> 8) & IntraLanes.EVEN) + (lower & IntraLanes.EVEN) + ((lower >>> 8) & IntraLanes.EVEN);
        }
    }

    /** The sum of all lanes of up to {@link #MAX_ADDITIONS} longs. */
    private static int sum(long[] luma, int start, int end) {
        long total = 0L;
        for (int i = start; i < end; i++) {
            total += luma[i];
        }
        return (int) ((total & 0xFFFFL) + ((total >>> 16) & 0xFFFFL) + ((total >>> 32) & 0xFFFFL) + (total >>> 48));
    }

    /**
     * Predicts a chroma block of the size of the last {@link #load}.
     *
     * @param alpha How much the chroma pixels change with the luma pixels, from -16 to 16 in units of 1/8 (CflAlphaU or CflAlphaV). If it's negative, chroma goes down where
     *              luma goes up. With 0, all pixels are {@code dc}.
     * @param dc The DC prediction of the block.
     */
    void predict(byte[] target, int offset, int stride, int width, int height, int alpha, int dc) {
        if (alpha == 0) {
            BasicIntraPredictor.fill(target, offset, stride, width, height, dc);
            return;
        }
        long[] luma = this.luma;
        // The product of alpha and the difference to the average is between -32640 and 32640. The bias makes it positive and sets the highest bit of a lane if it's at least 0.
        long factor = alpha << 1;
        long bias = (32768 - (alpha * this.average)) * IntraLanes.LANES;
        // 512 is left of the bias after the shift, together with this it makes 0 to 255 become 1024 to 1279
        long base = (dc + 512) * IntraLanes.LANES;
        int index = 0;
        for (int y = 0; y < height; y++, offset += stride) {
            for (int x = 0; x < width; x += 4) {
                long scaled = (luma[index++] * factor) + bias;
                // Round2Signed rounds away from 0, so positive values need 32 for that and negative ones 31
                scaled += ((scaled >>> 15) & IntraLanes.LANES) + (31L * IntraLanes.LANES);
                long values = ((scaled >>> 6) & 0x03FF03FF03FF03FFL) + base;
                if ((values & 0x0700070007000700L) != 0x0400040004000400L) {
                    // Clamps the values, which are between -512 and 1023 plus 1024, to 0..255. This is no method, because HotSpot wouldn't inline it for videos that hardly need
                    // it, and a call inside of the loop makes all of its rounds slower.
                    long positive = ((values >>> 10) & IntraLanes.LANES) * 255L;
                    long above = (((values >>> 8) | (values >>> 9)) & IntraLanes.LANES) * 255L;
                    values = (values | above) & positive;
                }
                IntraLanes.setInt(target, offset + x, IntraLanes.pack(values & IntraLanes.EVEN));
            }
        }
    }

}
