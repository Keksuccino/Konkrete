package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The recursive intra prediction of blocks with use_filter_intra (section 7.11.2.3 of the specification) for pixels with 10 and 12 bits. {@link RecursiveIntraPredictor} does it for pixels with one byte. It
 * predicts blocks of 4x2 pixels, and every one of them uses the pixels of the ones before it.
 */
final class ShortRecursiveIntraPredictor {

    /**
     * The taps for four pixels at once: {@code [mode * 14 + row * 7 + neighbor]} has the taps of one neighbor for the four pixels of a row. Lanes with negative taps borrow from the lane above them. That's
     * fine, because the sums get a bias that makes all lanes positive.
     */
    private static final long[] ROW_TAPS = createRowTaps();
    /** INTRA_FILTER_SCALE_BITS: how many bits the sums get shifted to the right. */
    private static final int SHIFT = 4;
    private static final long SHIFTED_LANES = (0xFFFF >> SHIFT) * ShortLanes.LANES;
    /** 1024 after the shift, and 0.5 for rounding. The sums are from -12276 to 28644 with 10 bits. */
    private static final long BIAS = ((1024 << SHIFT) + 8) * ShortLanes.LANES;
    /** Makes the bias as large as {@link ShortLanes#clamp} needs it. */
    private static final long CLAMP_BIAS = ShortLanes.TOP_BITS - (1024 * ShortLanes.LANES);

    /** If the pixels have 12 bits. */
    private final boolean deep;
    /** The highest value of a pixel in every lane. */
    private final long maximum;

    ShortRecursiveIntraPredictor(int bitDepth) {
        this.deep = bitDepth > 10;
        this.maximum = ((1 << bitDepth) - 1) * ShortLanes.LANES;
    }

    private static long[] createRowTaps() {
        long[] rowTaps = new long[5 * 14];
        for (int i = 0; i < rowTaps.length; i++) {
            int firstTap = ((i / 7) * 28) + (i % 7);
            for (int x = 0; x < 4; x++) rowTaps[i] += (long) RecursiveIntraPredictor.TAPS[firstTap + (x * 7)] << (x * 16);
        }
        return rowTaps;
    }

    /**
     * Predicts a block.
     *
     * @param mode filter_intra_mode, 0 to 4.
     * @param above The row above the block. The pixel in front of it has to be the one at the top left of the block.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     */
    void predict(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = ShortLanes.getPixel(above, aboveOffset - 2);
        for (int y = 0; y < height; y += 2) {
            int left0 = ShortLanes.getPixel(left, leftOffset);
            int left1 = ShortLanes.getPixel(left, leftOffset + leftStep);
            this.predictRows(target, offset, stride, width, mode * 14, above, aboveOffset, corner, left0, left1);
            corner = left1;
            leftOffset += leftStep << 1;
            above = target;
            aboveOffset = offset + stride;
            offset += stride << 1;
        }
    }

    private void predictRows(byte[] target, int offset, int stride, int width, int taps, byte[] above, int aboveOffset, int corner, int left0, int left1) {
        for (int x = 0; x < (width << 1); x += 8) {
            long pixels = ShortLanes.getRow(above, aboveOffset + x);
            long row0;
            long row1;
            if (this.deep) {
                // The sums of 12-bit pixels don't fit into a lane, so the lowest 4 bits of the pixels get their own sums. Only these ones need the shift.
                long high = (pixels >>> 4) & (0xFF * ShortLanes.LANES);
                long low = pixels & (15 * ShortLanes.LANES);
                row0 = sumFirstRow(taps, high, corner >> 4, left0 >> 4) + (((sumFirstRow(taps, low, corner & 15, left0 & 15) + BIAS) >>> SHIFT) & SHIFTED_LANES);
                row1 = sumSecondRow(taps, high, corner >> 4, left0 >> 4, left1 >> 4) + (((sumSecondRow(taps, low, corner & 15, left0 & 15, left1 & 15) + BIAS) >>> SHIFT) & SHIFTED_LANES);
            } else {
                row0 = ((sumFirstRow(taps, pixels, corner, left0) + BIAS) >>> SHIFT) & SHIFTED_LANES;
                row1 = ((sumSecondRow(taps, pixels, corner, left0, left1) + BIAS) >>> SHIFT) & SHIFTED_LANES;
            }
            row0 = ShortLanes.clampRarely(row0 + CLAMP_BIAS, this.maximum);
            row1 = ShortLanes.clampRarely(row1 + CLAMP_BIAS, this.maximum);
            ShortLanes.setRow(target, offset + x, row0);
            ShortLanes.setRow(target, offset + stride + x, row1);
            corner = (int) (pixels >>> 48);
            left0 = (int) (row0 >>> 48);
            left1 = (int) (row1 >>> 48);
        }
    }

    /** The first row never uses the pixel on the left of the second row. */
    private static long sumFirstRow(int taps, long above, int corner, int left0) {
        long[] rowTaps = ROW_TAPS;
        return (rowTaps[taps] * corner) + (rowTaps[taps + 1] * (above & 0xFFFFL)) + (rowTaps[taps + 2] * ((above >>> 16) & 0xFFFFL)) + (rowTaps[taps + 3] * ((above >>> 32) & 0xFFFFL)) + (rowTaps[taps + 4] * (above >>> 48)) + (rowTaps[taps + 5] * left0);
    }

    private static long sumSecondRow(int taps, long above, int corner, int left0, int left1) {
        return sumFirstRow(taps + 7, above, corner, left0) + (ROW_TAPS[taps + 13] * left1);
    }

}
