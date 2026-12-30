package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Math with four pixels of 10 or 12 bits inside of one long, used by everything that predicts inter blocks above 8 bits. {@link PixelLanes} is the same for 8 bits.<br><br>
 *
 * A long holds four 16-bit lanes with the pixels in their normal order, the left one in the lowest lane. That's how they are in the memory, so a long can be loaded from every position without any
 * shuffling. Blocks get processed in strips: columns with a width of 4 pixels, from the top to the bottom, with one long per row.<br><br>
 *
 * <b>Order of the predictions:</b> the ones of small blocks are stored strip by strip, from the left to the right. Large blocks ({@link #isLarge}) are stored row by row, because {@link ShortSubpelLoops} needs
 * them that way. Every row has {@link #LARGE_ROW_PADDING} more pixels then, which nobody uses. The size of the block decides about it, so everything that reads or writes predictions has to use the same width and
 * height. {@link #stripStep} and {@link #rowStep} are the distances in the array, so most code doesn't need to know which order it is.<br><br>
 *
 * Lanes never hold negative numbers, so they carry a bias. <b>Predictions</b> are {@code (pixel << shift) + 24576}. The shift is the one of preds of the specification (InterPostRound), see
 * {@link #predictionShift}: 4 for 10 bits and 2 for 12 bits. So the numbers have the same size for both. Without the bias, valid pixels are from 0 to 16383, but the filters overshoot by a lot: values are
 * between -7166 and 23546 after one filter, and between -20602 and 36983 after both. With the bias that's 3974 to 61559, and no other multiple of 8192 would keep all of them inside of 16 bits.<br><br>
 *
 * All sums are linear. So it doesn't matter if a product or an intermediate sum of a lane is negative or too large and takes something from the lane above it, as long as the final sum of every lane, including
 * its bias, fits into the lane.
 */
final class ShortPixelLanes {

    /** The lower 15 bits of every lane. */
    static final long LOW_15 = 0x7FFF * ShortLanes.LANES;
    static final int PREDICTION_BIAS = 24576;
    static final long PREDICTION_BIASES = PREDICTION_BIAS * ShortLanes.LANES;

    /** Pixels behind every row of the predictions of a large block. */
    static final int LARGE_ROW_PADDING = 8;
    /** Number of pixels from which on the long loops of {@link ShortLargeBlockPredictor} are worth it. They need some time to start, so smaller blocks aren't faster with them. */
    private static final int LARGE_BLOCK = 512;
    /**
     * Enough space for the predictions of the largest block. Together with the header of the array, it's a multiple of 4096 bytes, {@link ShortSubpelLoops} explains why.
     */
    static final int PREDICTION_LONGS = ((((((128 + LARGE_ROW_PADDING) * 128 * 2) + 16 + 4095) & -4096) - 16) >> 3);

    private ShortPixelLanes() {
    }

    /**
     * If {@link ShortLargeBlockPredictor} predicts a block, so its predictions are stored row by row. That's never the case on processors where strips are faster for all sizes.
     */
    static boolean isLarge(int width, int height) {
        return ShortLargeBlockPredictor.IS_FASTER && (width >= 8) && ((width * height) >= LARGE_BLOCK);
    }

    /**
     * Distance between the predictions of two strips, in longs.
     */
    static int stripStep(int width, int height) {
        return isLarge(width, height) ? 1 : height;
    }

    /**
     * Distance between the predictions of two rows of a strip, in longs.
     */
    static int rowStep(int width, int height) {
        return isLarge(width, height) ? ((width + LARGE_ROW_PADDING) >> 2) : 1;
    }

    /**
     * How much larger predictions are than pixels, as a shift (InterPostRound of the specification for compound blocks).
     */
    static int predictionShift(int bitDepth) {
        return 14 - bitDepth;
    }

    /**
     * Rounds down, clips and writes the 4 pixels of a row of a strip.
     *
     * @param lanes The pixels in lanes with {@code pixel << shift}, plus a fraction below {@code 1 << shift}. <b>There is no bias</b>, so negative pixels are allowed to take something from the lane above
     *              them. With a sum of bitDepth and shift of 14, the lanes can be from -24576 to 40959, and with a sum of 15 from -16384 to 49151.
     * @param bitDepth 10 or 12. It should be a constant like the shift, so the JIT compiler can simplify the method.
     * @param shift At least 1.
     */
    static void store(byte[] target, int offset, long lanes, int bitDepth, int shift) {
        long mask = ((1 << bitDepth) - 1) * ShortLanes.LANES;
        long pixels = (lanes >>> shift) & mask;
        int end = 1 << (bitDepth + shift);
        // Everything that isn't a valid pixel has a bit above the ones of the pixel. That's rare, and clipping is slow.
        if ((lanes & ((65536 - end) * ShortLanes.LANES)) != 0L) {
            // This has to stay here instead of in a method of its own: it's so rare that the JIT compiler would not inline it, and then a loop would save all of its registers in every iteration, only for the
            // case that the method gets called.
            // The bias makes all lanes positive again. Half of the values leave the highest bit of the lanes free for comparing them.
            int bias = (65536 - end) >> 1;
            long halves = (((lanes + (bias * ShortLanes.LANES)) >>> 1) & LOW_15) | ShortLanes.TOP_BITS;
            // The highest bit stays if the value isn't below the limit
            long valid = halves - ((bias >> 1) * ShortLanes.LANES);
            long positive = valid & ShortLanes.TOP_BITS;
            long large = (halves - (((bias + end) >> 1) * ShortLanes.LANES)) & ShortLanes.TOP_BITS;
            pixels = ((valid >>> (shift - 1)) | ShortLanes.mask(large)) & ShortLanes.mask(positive) & mask;
        }
        LONGS.set(target, offset, pixels);
    }

    /**
     * The average of every lane, rounded down. The sum of two lanes would need 17 bits, this never needs more than 16.
     */
    static long average(long a, long b) {
        return (a & b) + (((a ^ b) >>> 1) & LOW_15);
    }

}
