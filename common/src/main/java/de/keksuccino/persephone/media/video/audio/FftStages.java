package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The last stages of a complex FFT. Every stage combines 4 finished FFTs to one that is 4 times larger, until there is only one left. The codecs calculate the first, smallest FFTs on their own, because the
 * best way to do that depends on their size.<br><br>
 *
 * Real and imaginary parts are interleaved. In the order of the memory, the 4 FFTs of a block belong to the points 0, 2, 1 and 3 of every 4 points of their input. For sizes that are a power of 2, that's
 * the usual bit reversal.
 */
@ApiStatus.Internal
public final class FftStages {

    /** Number of floats, so twice the number of points. */
    private final int size;
    /** Number of floats of the FFTs before the first stage. */
    private final int firstBlock;
    /**
     * The twiddle factors of all stages behind each other. A stage that combines blocks of n points has 6 values for each of these n points: cos and sin of -2 pi / (4 n) times 1, 2 and 3 times the point.
     */
    private final float[] twiddles;

    /**
     * @param points Points of the complete FFT.
     * @param firstBlockPoints Points of the finished FFTs. The complete FFT has 1, 4, 16, 64... times as many.
     */
    public FftStages(int points, int firstBlockPoints) {
        this.size = 2 * points;
        this.firstBlock = 2 * firstBlockPoints;
        // The sizes of the stages are a geometric series
        this.twiddles = new float[2 * (points - firstBlockPoints)];
        int position = 0;
        for (int blockPoints = firstBlockPoints; blockPoints < points; blockPoints *= 4) {
            for (int point = 0; point < blockPoints; point++) {
                for (int factor = 1; factor <= 3; factor++) {
                    double angle = ((-0.5D * Math.PI) / blockPoints) * (point * factor);
                    this.twiddles[position++] = (float) Math.cos(angle);
                    this.twiddles[position++] = (float) Math.sin(angle);
                }
            }
        }
    }

    public void apply(float @NotNull [] work) {
        int twiddle = 0;
        for (int block = this.firstBlock; block < this.size; block *= 4) {
            combineBlocks(work, this.size, block, this.twiddles, twiddle);
            twiddle += 3 * block;
        }
    }

    /**
     * Applies one stage to all blocks.
     *
     * @param block Number of floats of a finished FFT.
     */
    private static void combineBlocks(float @NotNull [] work, int size, int block, float @NotNull [] twiddles, int twiddle) {
        for (int start = 0; start < size; start += 4 * block) {
            int w = twiddle;
            for (int i0 = start; i0 < (start + block); i0 += 2) {
                int i2 = i0 + block;
                int i1 = i2 + block;
                int i3 = i1 + block;
                float real1 = (work[i1] * twiddles[w]) - (work[i1 + 1] * twiddles[w + 1]);
                float imag1 = (work[i1] * twiddles[w + 1]) + (work[i1 + 1] * twiddles[w]);
                float real2 = (work[i2] * twiddles[w + 2]) - (work[i2 + 1] * twiddles[w + 3]);
                float imag2 = (work[i2] * twiddles[w + 3]) + (work[i2 + 1] * twiddles[w + 2]);
                float real3 = (work[i3] * twiddles[w + 4]) - (work[i3 + 1] * twiddles[w + 5]);
                float imag3 = (work[i3] * twiddles[w + 5]) + (work[i3 + 1] * twiddles[w + 4]);
                w += 6;
                float sumReal02 = work[i0] + real2;
                float sumImag02 = work[i0 + 1] + imag2;
                float diffReal02 = work[i0] - real2;
                float diffImag02 = work[i0 + 1] - imag2;
                float sumReal13 = real1 + real3;
                float sumImag13 = imag1 + imag3;
                float diffReal13 = real1 - real3;
                float diffImag13 = imag1 - imag3;
                work[i0] = sumReal02 + sumReal13;
                work[i0 + 1] = sumImag02 + sumImag13;
                work[i2] = diffReal02 + diffImag13;
                work[i2 + 1] = diffImag02 - diffReal13;
                work[i1] = sumReal02 - sumReal13;
                work[i1 + 1] = sumImag02 - sumImag13;
                work[i3] = diffReal02 - diffImag13;
                work[i3 + 1] = diffImag02 + diffReal13;
            }
        }
    }

}
