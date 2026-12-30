package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;

/**
 * Calculates the left and the right channel of frames that don't store them directly (section 4.3.11). There are two ways, and a frame can use both of them for different bands:
 * <ul>
 *     <li><b>Mid and side:</b> the first channel has what both sides have in common, and the second one has the difference between them. That needs less data if both sides are similar.</li>
 *     <li><b>Intensity:</b> the bands above the last value of the second channel are only stored once, in the first channel. Instead of scale factors, the second channel has a position between left and
 *     right for them. That's only good enough for high frequencies with very low bitrates.</li>
 * </ul>
 */
final class JointStereo {

    private static final float HALF_POWER = (float) Math.sqrt(0.5D);
    private static final int MAX_POSITION_MPEG2 = 30;
    /** The factors of the left and the right channel for every position with MPEG-1. */
    private static final float[][] FACTORS_MPEG1 = new float[7][2];
    /** The same for MPEG-2, with steps of 1.5 dB and 3 dB. */
    private static final float[][][] FACTORS_MPEG2 = new float[2][MAX_POSITION_MPEG2 + 1][2];

    static {
        for (int position = 0; position < 7; position++) {
            // The specification has tan(position * pi / 12), as ratio of left and right. The last position would be infinite, but both factors are finite
            double sine = Math.sin((position * Math.PI) / 12.0D);
            double cosine = Math.cos((position * Math.PI) / 12.0D);
            FACTORS_MPEG1[position][0] = (float) (sine / (sine + cosine));
            FACTORS_MPEG1[position][1] = (float) (cosine / (sine + cosine));
        }
        for (int coarse = 0; coarse < 2; coarse++) {
            for (int position = 0; position <= MAX_POSITION_MPEG2; position++) {
                float factor = (float) Math.pow(2.0D, ((position + 1) / 2) * ((coarse == 0) ? -0.25D : -0.5D));
                FACTORS_MPEG2[coarse][position][0] = ((position & 1) != 0) ? factor : 1.0F;
                FACTORS_MPEG2[coarse][position][1] = ((position & 1) != 0) ? 1.0F : factor;
            }
        }
    }

    private JointStereo() {
    }

    /**
     * Replaces mid and side with left and right.
     *
     * @param end Behind the last line of both channels that can be different from 0.
     */
    static void applyMidSide(float @NotNull [] left, float @NotNull [] right, int end) {
        applyMidSide(left, right, 0, end, 1);
    }

    private static void applyMidSide(float @NotNull [] left, float @NotNull [] right, int start, int end, int step) {
        for (int line = start; line < end; line += step) {
            float mid = left[line] * HALF_POWER;
            float side = right[line] * HALF_POWER;
            left[line] = mid + side;
            right[line] = mid - side;
        }
    }

    /**
     * Does the same for frames with intensity stereo.
     *
     * @param info The settings of the second channel. They also count for the first one, because both must have the same kind of blocks.
     * @param positions The scale factors of the second channel.
     * @param midSide If the bands without a position are stored as mid and side.
     */
    static void applyIntensity(float @NotNull [] left, float @NotNull [] right, @NotNull GranuleInfo info, @NotNull ScaleFactors positions, boolean mpeg1, boolean midSide) {
        BandLayout layout = info.layout;
        float[][] factors = mpeg1 ? FACTORS_MPEG1 : FACTORS_MPEG2[positions.coarsePositions ? 1 : 0];
        // For every block, one bit that tells if a higher band has own values in the second channel. All bands below that one have some too, or they are silent there
        int stored = 0;
        for (int band = layout.count - 1; band >= 0; band--) {
            int start = layout.getFirstLine(band);
            int step = layout.isShort(band) ? 3 : 1;
            int end = start + (step * layout.getLines(band));
            // The long block of mixed ones has the lowest frequencies of all three short ones
            int blocks = layout.isShort(band) ? (1 << layout.blocks[band]) : 7;
            if (((stored & blocks) == 0) && !isSilent(right, start, end, step)) stored |= blocks;
            int position = positions.positions[band];
            if (((stored & blocks) != 0) || (position == ScaleFactors.NO_POSITION)) {
                if (midSide) applyMidSide(left, right, start, end, step);
                continue;
            }
            float leftFactor = factors[position][0];
            float rightFactor = factors[position][1];
            for (int line = start; line < end; line += step) {
                right[line] = left[line] * rightFactor;
                left[line] *= leftFactor;
            }
        }
    }

    private static boolean isSilent(float @NotNull [] spectrum, int start, int end, int step) {
        for (int line = start; line < end; line += step) {
            if (spectrum[line] != 0.0F) return false;
        }
        return true;
    }

}
