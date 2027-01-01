package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Mixes 32 subbands into the sound of one channel (section 4.3.12.6). Every step gets one sample S of every subband and gives 32 samples of the sound:
 * <ol>
 *     <li>The subbands get transformed to 64 values: {@code V[i] = sum of S[k] * cos(pi / 64 * (16 + i) * (2 * k + 1))}. Only 32 of them are different: they are the values
 *     {@code C[n] = sum of S[k] * cos(pi / 64 * n * (2 * k + 1))} for n from 0 to 31, which is a DCT-II, and mirrored copies of them.</li>
 *     <li>Every sample of the sound is a sum of 16 values, one of every step from the current one to the one 15 steps ago, multiplied with a window.</li>
 * </ol>
 */
final class PolyphaseFilterbank {

    private static final int SUBBANDS = HybridFilterbank.SUBBANDS;
    /** How many steps a sample of the sound depends on. */
    private static final int STEPS = 16;
    /** For 16-bit samples, see {@link de.keksuccino.persephone.media.video.audio.ChannelMixer#write(float[][], int, int, short[], int)}. */
    private static final double SCALE = 32768.0D;

    /**
     * The first half of the window D (table 22), multiplied with 65536. The other half is the same backwards. The specification has the negated values for every second group of 64, see
     * {@link #createWindow()}.
     */
    private static final int[] HALF_WINDOW = {
            0, -1, -1, -1, -1, -1, -1, -2, -2, -2, -2, -3, -3, -4, -4, -5,
            -5, -6, -7, -7, -8, -9, -10, -11, -13, -14, -16, -17, -19, -21, -24, -26,
            -29, -31, -35, -38, -41, -45, -49, -53, -58, -63, -68, -73, -79, -85, -91, -97,
            -104, -111, -117, -125, -132, -139, -147, -154, -161, -169, -176, -183, -190, -196, -202, -208,
            -213, -218, -222, -225, -227, -228, -228, -227, -224, -221, -215, -208, -200, -189, -177, -163,
            -146, -127, -106, -83, -57, -29, 2, 36, 72, 111, 153, 197, 244, 294, 347, 401,
            459, 519, 581, 645, 711, 779, 848, 919, 991, 1064, 1137, 1210, 1283, 1356, 1428, 1498,
            1567, 1634, 1698, 1759, 1817, 1870, 1919, 1962, 2001, 2032, 2057, 2075, 2085, 2087, 2080, 2063,
            2037, 2000, 1952, 1893, 1822, 1739, 1644, 1535, 1414, 1280, 1131, 970, 794, 605, 402, 185,
            -45, -288, -545, -814, -1095, -1388, -1692, -2006, -2330, -2663, -3004, -3351, -3705, -4063, -4425, -4788,
            -5153, -5517, -5879, -6237, -6589, -6935, -7271, -7597, -7910, -8209, -8491, -8755, -8998, -9219, -9416, -9585,
            -9727, -9838, -9916, -9959, -9966, -9935, -9863, -9750, -9592, -9389, -9139, -8840, -8492, -8092, -7640, -7134,
            -6574, -5959, -5288, -4561, -3776, -2935, -2037, -1082, -70, 998, 2122, 3300, 4533, 5818, 7154, 8540,
            9975, 11455, 12980, 14548, 16155, 17799, 19478, 21189, 22929, 24694, 26482, 28289, 30112, 31947, 33791, 35640,
            37489, 39336, 41176, 43006, 44821, 46617, 48390, 50137, 51853, 53534, 55178, 56778, 58333, 59838, 61289, 62684,
            64019, 65290, 66494, 67629, 68692, 69679, 70590, 71420, 72169, 72835, 73415, 73908, 74313, 74630, 74856, 74992,
            75038
    };
    /** The window D with a factor for 16-bit samples, split into 32 values for every step. */
    static final float[][] WINDOW = createWindow();
    /** The factors {@code 1 / (2 * cos(pi / (2 * N) * (2 * i + 1)))} of {@link #transform(float[], float[], int)} for the sizes N = 32, 16, 8, 4 and 2, behind each other. */
    private static final float[] TRANSFORM_FACTORS = createTransformFactors();

    /**
     * The values V of the last 16 steps, as a ring. The first index is 0 for the first half of the values and 1 for the second one, because the window always needs only one of them. All of these are own
     * arrays for a reason, see {@link #addProducts}.
     */
    private final float[][][] history = new float[2][STEPS][SUBBANDS];
    /** Which step in the history is the last one. */
    private int newest;
    private final float[] work = new float[2 * SUBBANDS];
    private final float[] sums = new float[SUBBANDS];

    private static float @NotNull [] @NotNull [] createWindow() {
        float[][] window = new float[STEPS][SUBBANDS];
        for (int i = 0; i < (STEPS * SUBBANDS); i++) {
            int value = HALF_WINDOW[Math.min(i, (STEPS * SUBBANDS) - i)];
            double sign = (((i >> 6) & 1) == 0) ? 1.0D : -1.0D;
            window[i / SUBBANDS][i % SUBBANDS] = (float) (value * sign * (SCALE / 65536.0D));
        }
        return window;
    }

    private static float @NotNull [] createTransformFactors() {
        float[] factors = new float[SUBBANDS - 1];
        int position = 0;
        for (int size = SUBBANDS; size > 1; size /= 2) {
            for (int i = 0; i < (size / 2); i++) factors[position++] = (float) (0.5D / Math.cos((Math.PI / (2 * size)) * ((2 * i) + 1)));
        }
        return factors;
    }

    void reset() {
        for (float[][] half : this.history) {
            for (float[] values : half) Arrays.fill(values, 0.0F);
        }
    }

    /**
     * Calculates the sound of a granule.
     *
     * @param subbands 18 times one sample of all 32 subbands.
     * @param samples Gets 576 samples, with the range of 16-bit samples but not limited to it.
     * @param offset Index of the first one.
     */
    void transform(float @NotNull [] subbands, float @NotNull [] samples, int offset) {
        for (int row = 0; row < subbands.length; row += SUBBANDS) {
            this.newest = (this.newest + 1) & (STEPS - 1);
            this.addStep(subbands, row);
            this.applyWindow(samples, offset + row);
        }
    }

    /**
     * Calculates the values V of a new step.<br><br>
     *
     * A DCT-II with N values can be split into two with N / 2 values: the results with even numbers only need the sums of every two mirrored values. The ones with odd numbers need the differences,
     * multiplied with a factor, and are the sums of every two neighbors of the smaller transform.
     */
    private void addStep(float @NotNull [] subbands, int start) {
        float[] work = this.work;
        for (int i = 0; i < 16; i++) {
            float low = subbands[start + i];
            float high = subbands[(start + 31) - i];
            work[i] = low + high;
            work[16 + i] = (low - high) * TRANSFORM_FACTORS[i];
        }
        transform16(work, 0);
        transform16(work, 16);
        // The values C with even numbers are in the first half of the work array now, and the ones with odd numbers are the sums of two neighbors in the second half
        float[] first = this.history[0][this.newest];
        float[] second = this.history[1][this.newest];
        // C[16] to C[31] are the start of the first half of V. The rest of it is the same backwards and negated, with a 0 in between
        for (int i = 0; i < 8; i++) {
            float even = work[8 + i];
            float odd = work[24 + i] + ((i < 7) ? work[25 + i] : 0.0F);
            first[2 * i] = even;
            first[(2 * i) + 1] = odd;
            if (i > 0) first[32 - (2 * i)] = -even;
            first[31 - (2 * i)] = -odd;
        }
        first[16] = 0.0F;
        // C[0] is in the middle of the second half, with C[1] to C[15] on both sides, and C[16] is its first value. All of them are negated
        for (int i = 0; i < 8; i++) {
            float even = work[i];
            float odd = work[16 + i] + work[17 + i];
            second[16 - (2 * i)] = -even;
            second[15 - (2 * i)] = -odd;
            second[16 + (2 * i)] = -even;
            second[17 + (2 * i)] = -odd;
        }
        second[0] = -work[8];
    }

    /**
     * A DCT-II with 16 values. The result replaces the input.
     */
    private static void transform16(float @NotNull [] work, int start) {
        float a0 = work[start] + work[start + 15];
        float a1 = work[start + 1] + work[start + 14];
        float a2 = work[start + 2] + work[start + 13];
        float a3 = work[start + 3] + work[start + 12];
        float a4 = work[start + 4] + work[start + 11];
        float a5 = work[start + 5] + work[start + 10];
        float a6 = work[start + 6] + work[start + 9];
        float a7 = work[start + 7] + work[start + 8];
        float b0 = (work[start] - work[start + 15]) * TRANSFORM_FACTORS[16];
        float b1 = (work[start + 1] - work[start + 14]) * TRANSFORM_FACTORS[17];
        float b2 = (work[start + 2] - work[start + 13]) * TRANSFORM_FACTORS[18];
        float b3 = (work[start + 3] - work[start + 12]) * TRANSFORM_FACTORS[19];
        float b4 = (work[start + 4] - work[start + 11]) * TRANSFORM_FACTORS[20];
        float b5 = (work[start + 5] - work[start + 10]) * TRANSFORM_FACTORS[21];
        float b6 = (work[start + 6] - work[start + 9]) * TRANSFORM_FACTORS[22];
        float b7 = (work[start + 7] - work[start + 8]) * TRANSFORM_FACTORS[23];
        transform8(a0, a1, a2, a3, a4, a5, a6, a7, work, start);
        transform8(b0, b1, b2, b3, b4, b5, b6, b7, work, start + 1);
        for (int i = start + 1; i < (start + 15); i += 2) work[i] += work[i + 2];
    }

    /**
     * A DCT-II with 8 values. The results go to every second place of the output.
     */
    private static void transform8(float x0, float x1, float x2, float x3, float x4, float x5, float x6, float x7, float @NotNull [] output, int start) {
        float a0 = x0 + x7;
        float a1 = x1 + x6;
        float a2 = x2 + x5;
        float a3 = x3 + x4;
        float even0 = a0 + a3;
        float even1 = a1 + a2;
        float odd0 = (a0 - a3) * TRANSFORM_FACTORS[28];
        float odd1 = (a1 - a2) * TRANSFORM_FACTORS[29];
        float last = (odd0 - odd1) * TRANSFORM_FACTORS[30];
        output[start] = even0 + even1;
        output[start + 4] = (odd0 + odd1) + last;
        output[start + 8] = (even0 - even1) * TRANSFORM_FACTORS[30];
        output[start + 12] = last;
        float b0 = (x0 - x7) * TRANSFORM_FACTORS[24];
        float b1 = (x1 - x6) * TRANSFORM_FACTORS[25];
        float b2 = (x2 - x5) * TRANSFORM_FACTORS[26];
        float b3 = (x3 - x4) * TRANSFORM_FACTORS[27];
        even0 = b0 + b3;
        even1 = b1 + b2;
        odd0 = (b0 - b3) * TRANSFORM_FACTORS[28];
        odd1 = (b1 - b2) * TRANSFORM_FACTORS[29];
        last = (odd0 - odd1) * TRANSFORM_FACTORS[30];
        float middle = (odd0 + odd1) + last;
        float half = (even0 - even1) * TRANSFORM_FACTORS[30];
        output[start + 2] = (even0 + even1) + middle;
        output[start + 6] = middle + half;
        output[start + 10] = half + last;
        output[start + 14] = last;
    }

    /**
     * Calculates 32 samples out of the last 16 steps. They alternate between the first and the second half of their values V.
     */
    private void applyWindow(float @NotNull [] samples, int offset) {
        float[] sums = this.sums;
        float[][] first = this.history[0];
        float[][] second = this.history[1];
        Arrays.fill(sums, 0.0F);
        for (int age = 0; age < STEPS; age += 4) {
            int step = (this.newest - age) + STEPS;
            addProducts(first[step & 15], WINDOW[age], second[(step - 1) & 15], WINDOW[age + 1], first[(step - 2) & 15], WINDOW[age + 2], second[(step - 3) & 15], WINDOW[age + 3], sums);
        }
        System.arraycopy(sums, 0, samples, offset, SUBBANDS);
    }

    /**
     * Without SIMD instructions, this loop would need the most time of the whole decoder. Java only uses them if all arrays get accessed with the same index. With different offsets, it would have to prove
     * that no value of the sums is one of the later inputs, which it can't. So don't replace the arrays with parts of a larger one. With twice as many products in the loop, it's slower again.
     */
    private static void addProducts(float @NotNull [] values0, float @NotNull [] window0, float @NotNull [] values1, float @NotNull [] window1, float @NotNull [] values2, float @NotNull [] window2, float @NotNull [] values3, float @NotNull [] window3, float @NotNull [] sums) {
        for (int i = 0; i < SUBBANDS; i++) sums[i] += (values0[i] * window0[i]) + (values1[i] * window1[i]) + (values2[i] * window2[i]) + (values3[i] * window3[i]);
    }

}
