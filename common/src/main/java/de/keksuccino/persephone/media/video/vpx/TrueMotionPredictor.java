package de.keksuccino.persephone.media.video.vpx;

import de.keksuccino.persephone.media.video.decoder.pixel.ConstantAdder;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.INTS;
import static de.keksuccino.persephone.media.video.decoder.pixel.ByteAccess.LONGS;

/**
 * The intra prediction mode TM_PRED (section 8.5.1.1 of the VP9 specification, section 12.2 of RFC 6386 for VP8): every pixel is the one above the block plus the difference between the one on
 * the left of the block and the one at its top left.
 */
public final class TrueMotionPredictor {

    private TrueMotionPredictor() {
    }

    /**
     * Predicts a block.
     *
     * @param width 4 or a multiple of 8.
     * @param above The row above the block.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     * @param corner The pixel at the top left of the block, 0 to 255.
     */
    public static void predict(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, int corner) {
        for (int y = 0; y < height; y++) {
            // All pixels of a row get the same difference
            int difference = (left[leftOffset] & 255) - corner;
            long invert = difference >> 31;
            int rest = Math.abs(difference);
            byte[] source = above;
            int position = aboveOffset;
            // Nearly always a single round
            do {
                long add = Math.min(rest, ConstantAdder.MAX_STEP) * ConstantAdder.EVERY_BYTE;
                if (width == 4) {
                    INTS.set(target, offset, (int) ConstantAdder.addSaturated((int) INTS.get(source, position), add, invert));
                } else {
                    for (int x = 0; x < width; x += 8) LONGS.set(target, offset + x, ConstantAdder.addSaturated((long) LONGS.get(source, position + x), add, invert));
                }
                source = target;
                position = offset;
                rest -= ConstantAdder.MAX_STEP;
            } while (rest > 0);
            offset += stride;
            leftOffset += leftStep;
        }
    }

}
