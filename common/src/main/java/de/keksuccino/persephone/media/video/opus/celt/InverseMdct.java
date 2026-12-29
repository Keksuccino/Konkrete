package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.audio.FftStages;
import org.jetbrains.annotations.NotNull;

/**
 * The inverse MDCT (RFC 6716, section 4.3.7) for one block size: 120, 240, 480 or 960.<br><br>
 *
 * For a spectrum X with N bins, the full result has 2 N samples: {@code y[i] = sum of X[k] * cos(pi / N * (i + 0.5 + N / 2) * (k + 0.5))}. Only N of them are different, the others are mirrored copies.
 * With the DCT-IV {@code u[i] = sum of X[k] * cos(pi / N * (i + 0.5) * (k + 0.5))}, the samples from N / 2 to 3 N / 2 are {@code -u[N - 1]} to {@code -u[0]}. So this class only calculates these
 * ones, through a complex FFT with N / 2 points, and {@link ChannelOutput} does the rest.
 */
final class InverseMdct {

    /** The FFT starts with blocks of 15 points. */
    private static final int BASE_POINTS = 15;
    private static final float COS_72 = (float) Math.cos(0.4D * Math.PI);
    private static final float SIN_72 = (float) Math.sin(0.4D * Math.PI);
    private static final float COS_144 = (float) Math.cos(0.8D * Math.PI);
    private static final float SIN_144 = (float) Math.sin(0.8D * Math.PI);
    private static final float SIN_120 = (float) Math.sin((2.0D / 3.0D) * Math.PI);

    /** N. */
    private final int length;
    /** cos and sin of -pi / N * (k + 1/8) for every FFT point k. */
    private final float[] twiddles;
    /** Where the FFT needs every input point, as index of its real part. */
    private final short[] inputPositions;
    /** The FFT continues with pairs of blocks, if the number of points needs it. */
    private final boolean hasPairs;
    /** The twiddle factors of the stage that combines two blocks of 15 points: cos and sin of -2 pi / 30 times the point. */
    private final float[] pairTwiddles = new float[2 * BASE_POINTS];
    /** Everything after the blocks of 15 or 30 points. */
    private final FftStages stages;

    InverseMdct(int length) {
        this.length = length;
        int points = length / 2;
        this.twiddles = new float[length];
        for (int k = 0; k < points; k++) {
            double angle = (-Math.PI / length) * (k + 0.125D);
            this.twiddles[2 * k] = (float) Math.cos(angle);
            this.twiddles[(2 * k) + 1] = (float) Math.sin(angle);
        }
        for (int point = 0; point < BASE_POINTS; point++) {
            double angle = (-Math.PI / BASE_POINTS) * point;
            this.pairTwiddles[2 * point] = (float) Math.cos(angle);
            this.pairTwiddles[(2 * point) + 1] = (float) Math.sin(angle);
        }
        this.hasPairs = (Integer.numberOfTrailingZeros(points) & 1) != 0;
        this.stages = new FftStages(points, this.hasPairs ? (2 * BASE_POINTS) : BASE_POINTS);
        this.inputPositions = new short[points];
        this.fillInputPositions(0, 0, 1, points);
    }

    /**
     * @param position Where the block starts in the memory of the FFT.
     * @param first The first input point of the block.
     * @param step Distance between two input points of the block.
     */
    private void fillInputPositions(int position, int first, int step, int points) {
        if (points == BASE_POINTS) {
            // The order that the two steps of transform15 need: 3 * 5 points without twiddle factors in between
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 5; j++) this.inputPositions[first + (step * (((5 * i) + (3 * j)) % 15))] = (short) (2 * (position + (((10 * i) + (6 * j)) % 15)));
            }
        } else if (points == (2 * BASE_POINTS)) {
            this.fillInputPositions(position, first, 2 * step, BASE_POINTS);
            this.fillInputPositions(position + BASE_POINTS, first + step, 2 * step, BASE_POINTS);
        } else {
            // The order 0, 2, 1, 3, see FftStages
            int blockPoints = points / 4;
            for (int i = 0; i < 4; i++) this.fillInputPositions(position + (i * blockPoints), first + ((Integer.reverse(i) >>> 30) * step), 4 * step, blockPoints);
        }
    }

    /**
     * Writes {@code -u[N - 1]} to {@code -u[0]} to the output.
     *
     * @param first The first bin in the spectrum.
     * @param step Distance between two bins, because short blocks are interleaved.
     * @param work Scratch memory with at least N values.
     */
    void transform(float @NotNull [] spectrum, int first, int step, float @NotNull [] output, int outputStart, float @NotNull [] work) {
        this.rotateInput(spectrum, first, step, work);
        int size = this.length;
        for (int i = 0; i < size; i += 2 * BASE_POINTS) transform15(work, i);
        if (this.hasPairs) combinePairs(work, size, this.pairTwiddles);
        this.stages.apply(work);
        this.rotateOutput(work, output, outputStart);
    }

    private void rotateInput(float @NotNull [] spectrum, int first, int step, float @NotNull [] work) {
        float[] twiddles = this.twiddles;
        short[] positions = this.inputPositions;
        int low = first;
        int high = first + ((this.length - 1) * step);
        for (int k = 0; k < positions.length; k++) {
            float real = spectrum[low];
            float imaginary = spectrum[high];
            low += 2 * step;
            high -= 2 * step;
            float cos = twiddles[2 * k];
            float sin = twiddles[(2 * k) + 1];
            int position = positions[k];
            work[position] = (real * cos) - (imaginary * sin);
            work[position + 1] = (real * sin) + (imaginary * cos);
        }
    }

    private void rotateOutput(float @NotNull [] work, float @NotNull [] output, int start) {
        float[] twiddles = this.twiddles;
        int last = this.length - 1;
        for (int i = 0; i < last; i += 2) {
            float real = work[i];
            float imaginary = work[i + 1];
            float cos = twiddles[i];
            float sin = twiddles[i + 1];
            // The even values of u are the real parts and the odd ones, backwards, the negated imaginary parts
            output[(start + last) - i] = (imaginary * sin) - (real * cos);
            output[start + i] = (real * sin) + (imaginary * cos);
        }
    }

    /**
     * An FFT with 15 points. Because 3 and 5 have no common factor, a special order of the points makes the twiddle factors between both steps unnecessary.
     *
     * @param i Index of the first point.
     */
    private static void transform15(float @NotNull [] work, int i) {
        transform5(work, i, i + 12, i + 24, i + 6, i + 18);
        transform5(work, i + 20, i + 2, i + 14, i + 26, i + 8);
        transform5(work, i + 10, i + 22, i + 4, i + 16, i + 28);
        transform3(work, i, i + 20, i + 10);
        transform3(work, i + 12, i + 2, i + 22);
        transform3(work, i + 24, i + 14, i + 4);
        transform3(work, i + 6, i + 26, i + 16);
        transform3(work, i + 18, i + 8, i + 28);
    }

    private static void transform5(float @NotNull [] work, int i0, int i1, int i2, int i3, int i4) {
        float real0 = work[i0];
        float imag0 = work[i0 + 1];
        float sumReal14 = work[i1] + work[i4];
        float sumImag14 = work[i1 + 1] + work[i4 + 1];
        float diffReal14 = work[i1] - work[i4];
        float diffImag14 = work[i1 + 1] - work[i4 + 1];
        float sumReal23 = work[i2] + work[i3];
        float sumImag23 = work[i2 + 1] + work[i3 + 1];
        float diffReal23 = work[i2] - work[i3];
        float diffImag23 = work[i2 + 1] - work[i3 + 1];
        work[i0] = real0 + sumReal14 + sumReal23;
        work[i0 + 1] = imag0 + sumImag14 + sumImag23;
        float centerReal1 = real0 + (COS_72 * sumReal14) + (COS_144 * sumReal23);
        float centerImag1 = imag0 + (COS_72 * sumImag14) + (COS_144 * sumImag23);
        float turnReal1 = (SIN_72 * diffImag14) + (SIN_144 * diffImag23);
        float turnImag1 = (SIN_72 * diffReal14) + (SIN_144 * diffReal23);
        work[i1] = centerReal1 + turnReal1;
        work[i1 + 1] = centerImag1 - turnImag1;
        work[i4] = centerReal1 - turnReal1;
        work[i4 + 1] = centerImag1 + turnImag1;
        float centerReal2 = real0 + (COS_144 * sumReal14) + (COS_72 * sumReal23);
        float centerImag2 = imag0 + (COS_144 * sumImag14) + (COS_72 * sumImag23);
        float turnReal2 = (SIN_144 * diffImag14) - (SIN_72 * diffImag23);
        float turnImag2 = (SIN_144 * diffReal14) - (SIN_72 * diffReal23);
        work[i2] = centerReal2 + turnReal2;
        work[i2 + 1] = centerImag2 - turnImag2;
        work[i3] = centerReal2 - turnReal2;
        work[i3 + 1] = centerImag2 + turnImag2;
    }

    private static void transform3(float @NotNull [] work, int i0, int i1, int i2) {
        float sumReal = work[i1] + work[i2];
        float sumImag = work[i1 + 1] + work[i2 + 1];
        float turnReal = SIN_120 * (work[i1 + 1] - work[i2 + 1]);
        float turnImag = SIN_120 * (work[i1] - work[i2]);
        float centerReal = work[i0] - (0.5F * sumReal);
        float centerImag = work[i0 + 1] - (0.5F * sumImag);
        work[i0] += sumReal;
        work[i0 + 1] += sumImag;
        work[i1] = centerReal + turnReal;
        work[i1 + 1] = centerImag - turnImag;
        work[i2] = centerReal - turnReal;
        work[i2 + 1] = centerImag + turnImag;
    }

    /**
     * Combines two finished FFTs with 15 points to one with 30 points, for all blocks.
     */
    private static void combinePairs(float @NotNull [] work, int size, float @NotNull [] twiddles) {
        int block = 2 * BASE_POINTS;
        for (int start = 0; start < size; start += 2 * block) {
            for (int i = 0; i < block; i += 2) {
                int i0 = start + i;
                int i1 = i0 + block;
                float cos = twiddles[i];
                float sin = twiddles[i + 1];
                float real0 = work[i0];
                float imag0 = work[i0 + 1];
                float real1 = (work[i1] * cos) - (work[i1 + 1] * sin);
                float imag1 = (work[i1] * sin) + (work[i1 + 1] * cos);
                work[i0] = real0 + real1;
                work[i0 + 1] = imag0 + imag1;
                work[i1] = real0 - real1;
                work[i1 + 1] = imag0 - imag1;
            }
        }
    }

}
