package de.keksuccino.persephone.media.video.vorbis;

import de.keksuccino.persephone.media.video.audio.InverseMdct;
import org.jetbrains.annotations.NotNull;

/**
 * Applies the windows and adds the overlapping halves of two blocks (sections 4.3.1 and 4.3.8 of the specification).<br><br>
 *
 * The shape of the overlap comes from the sizes of the two blocks and not from the window flags in the packets, which the specification allows ("Window shape decode" in
 * section 1.3.2). It's always the same in intact files, and it still gives a clean transition when packets are missing.
 */
final class OverlapAdd {

    /** The rising half of the windows of both block sizes. The falling half is the same backwards. */
    private final float[] shortSlope;
    private final float[] longSlope;

    OverlapAdd(int shortBlockSize, int longBlockSize) {
        this.shortSlope = InverseMdct.createSlope(shortBlockSize / 2);
        this.longSlope = (longBlockSize == shortBlockSize) ? this.shortSlope : InverseMdct.createSlope(longBlockSize / 2);
    }

    /**
     * Writes the samples between the center of the previous block and the center of the current one, which are a quarter of both block sizes together.
     *
     * @param previous The result of the {@link InverseMdct} for the previous block. Only the second half of it is needed.
     * @param previousLength Half of the previous block size.
     * @param current The result for the current block. Only the first half of it is needed.
     * @param output Gets the samples from index 0 on.
     */
    void write(float @NotNull [] previous, int previousLength, float @NotNull [] current, int currentLength, float @NotNull [] output) {
        float[] slope = (Math.min(previousLength, currentLength) == this.shortSlope.length) ? this.shortSlope : this.longSlope;
        int half = slope.length / 2;
        // A block that is longer than the overlap has a flat part with nothing to add
        int previousStart = previousLength / 2;
        int flat = previousStart - half;
        System.arraycopy(previous, previousStart, output, 0, flat);
        InverseMdct.overlap(previous, previousStart + flat, current, slope, output, flat);
        System.arraycopy(current, half, output, flat + slope.length, (currentLength / 2) - half);
    }

}
