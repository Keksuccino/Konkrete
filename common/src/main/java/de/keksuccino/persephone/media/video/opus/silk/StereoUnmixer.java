package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Converts the mid and the side channel to the left and the right one (section 4.2.8). Parts of the side channel are predicted from the mid channel.<br><br>
 *
 * This delays the samples by one. Mono frames get delayed the same way, so nothing jumps when the number of channels changes.
 */
final class StereoUnmixer {

    /** Table 6. */
    private static final FrequencyTable WEIGHTS_STAGE_1 = FrequencyTable.of(7, 2, 1, 1, 1, 10, 24, 8, 1, 1, 3, 23, 92, 23, 3, 1, 1, 8, 24, 10, 1, 1, 1, 2, 7);
    private static final FrequencyTable WEIGHTS_STAGE_2 = FrequencyTable.of(85, 86, 85);
    private static final FrequencyTable WEIGHTS_STAGE_3 = FrequencyTable.of(51, 51, 52, 51, 51);
    /** Table 8. */
    private static final FrequencyTable MID_ONLY = FrequencyTable.of(192, 64);
    /** Table 7 (Q13). */
    private static final int[] WEIGHTS = {-13732, -10050, -8266, -7526, -6500, -5000, -2950, -820, 820, 2950, 5000, 6500, 7526, 8266, 10050, 13732};
    /** Every frame starts with a smooth change to its weights, which takes this many milliseconds. */
    private static final int TRANSITION = 8;

    /** The weights of the last frame (Q13), first the one for the filtered mid channel and then the one for the unfiltered. */
    private int filteredWeight;
    private int directWeight;
    /** The weights of the current frame. */
    private int nextFilteredWeight;
    private int nextDirectWeight;
    /** The last two samples of the mid channel and the last one of the side channel. */
    private final short[] mid = new short[2 + SilkDecoder.MAX_FRAME_LENGTH];
    private short side;

    void reset() {
        Arrays.fill(this.mid, 0, 2, (short) 0);
        this.resetSide();
    }

    /**
     * Has to be called for the first stereo frame after mono ones.
     */
    void resetSide() {
        this.filteredWeight = 0;
        this.directWeight = 0;
        this.nextFilteredWeight = 0;
        this.nextDirectWeight = 0;
        this.side = 0;
    }

    /**
     * Skips the weights of a frame, or reads the ones for the next {@link #unmix} (section 4.2.7.1).
     */
    void readWeights(@NotNull RangeDecoder range, boolean skip) {
        int stage1 = WEIGHTS_STAGE_1.read(range);
        int filtered = readWeight(range, stage1 / 5);
        int direct = readWeight(range, stage1 % 5);
        if (skip) return;
        this.nextFilteredWeight = filtered - direct;
        this.nextDirectWeight = direct;
    }

    private static int readWeight(@NotNull RangeDecoder range, int highPart) {
        int index = WEIGHTS_STAGE_2.read(range) + (3 * highPart);
        int step = FixedPoint.multiplyQ16(WEIGHTS[index + 1] - WEIGHTS[index], 6554);
        return WEIGHTS[index] + (step * ((2 * WEIGHTS_STAGE_3.read(range)) + 1));
    }

    /**
     * Reads if a frame has no side channel (section 4.2.7.2).
     */
    static boolean readMidOnly(@NotNull RangeDecoder range) {
        return MID_ONLY.read(range) != 0;
    }

    /**
     * Converts one frame.
     *
     * @param side Null if the frame has no side channel.
     * @param position Where the frame starts in both arrays.
     */
    void unmix(short @NotNull [] mid, short @Nullable [] side, int position, int length, int kilohertz, short @NotNull [] left, short @NotNull [] right) {
        System.arraycopy(mid, position, this.mid, 2, length);
        int transition = TRANSITION * kilohertz;
        int scale = (1 << 16) / transition;
        // The difference and the weights between the old and the new ones only have 16 bits. They overflow if a weight changes by 4 or more, which encoders never do, but it's a part of the format.
        int filteredStep = FixedPoint.roundedShift((short) (this.nextFilteredWeight - this.filteredWeight) * scale, 16);
        int directStep = FixedPoint.roundedShift((short) (this.nextDirectWeight - this.directWeight) * scale, 16);
        int filteredWeight = this.filteredWeight;
        int directWeight = this.directWeight;
        short[] delayedMid = this.mid;
        int delayedSide = this.side;
        for (int i = 0; i < length; i++) {
            if (i < transition) {
                filteredWeight += filteredStep;
                directWeight += directStep;
            } else {
                filteredWeight = this.nextFilteredWeight;
                directWeight = this.nextDirectWeight;
            }
            int middle = delayedMid[i + 1];
            int filtered = (delayedMid[i] + (2 * middle) + delayedMid[i + 2]) << 9;
            // Q8
            int difference = (delayedSide << 8) + FixedPoint.multiplyQ16(filtered, (short) filteredWeight) + FixedPoint.multiplyQ16(middle << 11, (short) directWeight);
            difference = FixedPoint.clamp16(FixedPoint.roundedShift(difference, 8));
            left[i] = (short) FixedPoint.clamp16(middle + difference);
            right[i] = (short) FixedPoint.clamp16(middle - difference);
            delayedSide = (side != null) ? side[position + i] : 0;
        }
        this.side = (short) delayedSide;
        this.filteredWeight = this.nextFilteredWeight;
        this.directWeight = this.nextDirectWeight;
        this.keepLastSamples(length);
    }

    /**
     * Only delays the samples of a mono frame.
     */
    void delay(short @NotNull [] mid, int position, int length, short @NotNull [] output) {
        System.arraycopy(mid, position, this.mid, 2, length);
        System.arraycopy(this.mid, 1, output, 0, length);
        this.keepLastSamples(length);
    }

    private void keepLastSamples(int length) {
        this.mid[0] = this.mid[length];
        this.mid[1] = this.mid[length + 1];
    }

}
