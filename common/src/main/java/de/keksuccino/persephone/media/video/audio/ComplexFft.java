package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;

/**
 * A complex FFT for all sizes that {@link InverseMdct} needs. It starts with many small FFTs of 4 or 15 points, then combines pairs of them if the size needs it, and after that every stage combines 4
 * finished FFTs to one that is 4 times larger, until there is only one left.<br><br>
 *
 * Real and imaginary parts are interleaved. The input has to be in the order that the first step needs, see {@link #inputPositions}. The result is in the normal order.
 */
final class ComplexFft {

    private static final float COS_72 = (float) Math.cos(0.4D * Math.PI);
    private static final float SIN_72 = (float) Math.sin(0.4D * Math.PI);
    private static final float COS_144 = (float) Math.cos(0.8D * Math.PI);
    private static final float SIN_144 = (float) Math.sin(0.8D * Math.PI);
    private static final float SIN_120 = (float) Math.sin((2.0D / 3.0D) * Math.PI);

    /** Where every input point belongs, as index of its real part. */
    final short[] inputPositions;
    /** Number of floats, so twice the number of points. */
    private final int size;
    /** Number of floats of the FFTs in the first step. */
    private final int firstBlock;
    /** The twiddle factors for combining pairs: cos and sin of -2 pi / (2 n) times the point, with blocks of n points. Empty if there are no pairs. */
    private final float[] pairTwiddles;
    /**
     * The twiddle factors of all stages behind each other. A stage that combines blocks of n points has 6 values for each of these n points: cos and sin of -2 pi / (4 n) times 1, 2 and 3 times the point.
     */
    private final float[] stageTwiddles;

    /**
     * @param points 4 or 15, multiplied with a power of 2.
     */
    ComplexFft(int points) {
        int firstPoints = ((points % 15) == 0) ? 15 : 4;
        this.size = 2 * points;
        this.firstBlock = 2 * firstPoints;
        this.inputPositions = new short[points];
        this.fillInputPositions(0, 0, 1, points);
        boolean pairs = (Integer.numberOfTrailingZeros(points / firstPoints) & 1) != 0;
        this.pairTwiddles = new float[pairs ? this.firstBlock : 0];
        for (int i = 0; i < this.pairTwiddles.length; i += 2) setTwiddle(this.pairTwiddles, i, (-Math.PI / this.firstBlock) * i);
        int stagePoints = pairs ? (2 * firstPoints) : firstPoints;
        // The sizes of the stages are a geometric series
        this.stageTwiddles = new float[2 * (points - stagePoints)];
        int position = 0;
        for (int block = stagePoints; block < points; block *= 4) {
            for (int point = 0; point < block; point++) {
                for (int factor = 1; factor <= 3; factor++) {
                    setTwiddle(this.stageTwiddles, position, ((-0.5D * Math.PI) / block) * (point * factor));
                    position += 2;
                }
            }
        }
    }

    private static void setTwiddle(float @NotNull [] twiddles, int position, double angle) {
        twiddles[position] = (float) Math.cos(angle);
        twiddles[position + 1] = (float) Math.sin(angle);
    }

    /**
     * An FFT consists of one for all even points and one for all odd points of its input, and so do both of them again.
     *
     * @param position Where the FFT is in the memory.
     * @param first Its first input point.
     * @param step Distance between two of its input points.
     */
    private void fillInputPositions(int position, int first, int step, int points) {
        if (points == 1) {
            this.inputPositions[first] = (short) (2 * position);
        } else if (points == 15) {
            // 3 * 5 points without twiddle factors in between, see transform15
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 5; j++) this.inputPositions[first + (step * (((5 * i) + (3 * j)) % 15))] = (short) (2 * (position + (((10 * i) + (6 * j)) % 15)));
            }
        } else {
            int half = points / 2;
            this.fillInputPositions(position, first, 2 * step, half);
            this.fillInputPositions(position + half, first + step, 2 * step, half);
        }
    }

    /**
     * Calculates the FFT.
     *
     * @param work The points in the order of {@link #inputPositions}. They get replaced with the result.
     */
    void transform(float @NotNull [] work) {
        int size = this.size;
        int block = this.firstBlock;
        boolean pairs = this.pairTwiddles.length > 0;
        // Both sizes have their own call for the pairs, because the loops in there are faster with a constant length
        if (block == (2 * 4)) {
            for (int i = 0; i < size; i += 2 * 4) transform4(work, i);
            if (pairs) combinePairs(work, size, 2 * 4, this.pairTwiddles);
        } else {
            for (int i = 0; i < size; i += 2 * 15) transform15(work, i);
            if (pairs) combinePairs(work, size, 2 * 15, this.pairTwiddles);
        }
        if (pairs) block *= 2;
        int twiddle = 0;
        for (; block < size; block *= 4) {
            combineBlocks(work, size, block, this.stageTwiddles, twiddle);
            twiddle += 3 * block;
        }
    }

    /**
     * An FFT with 4 points, which are in the order 0, 2, 1, 3.
     *
     * @param i Index of the first point.
     */
    private static void transform4(float @NotNull [] work, int i) {
        float sumReal02 = work[i] + work[i + 2];
        float sumImag02 = work[i + 1] + work[i + 3];
        float diffReal02 = work[i] - work[i + 2];
        float diffImag02 = work[i + 1] - work[i + 3];
        float sumReal13 = work[i + 4] + work[i + 6];
        float sumImag13 = work[i + 5] + work[i + 7];
        float diffReal13 = work[i + 4] - work[i + 6];
        float diffImag13 = work[i + 5] - work[i + 7];
        work[i] = sumReal02 + sumReal13;
        work[i + 1] = sumImag02 + sumImag13;
        work[i + 2] = diffReal02 + diffImag13;
        work[i + 3] = diffImag02 - diffReal13;
        work[i + 4] = sumReal02 - sumReal13;
        work[i + 5] = sumImag02 - sumImag13;
        work[i + 6] = diffReal02 - diffImag13;
        work[i + 7] = diffImag02 + diffReal13;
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
     * Combines every two neighbors of finished FFTs to one that is twice as large.
     *
     * @param block Number of floats of a finished FFT.
     */
    private static void combinePairs(float @NotNull [] work, int size, int block, float @NotNull [] twiddles) {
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

    /**
     * Combines every four neighbors of finished FFTs to one that is 4 times larger. In the order of the memory, they belong to the points 0, 2, 1 and 3 of every 4 points of the input.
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
