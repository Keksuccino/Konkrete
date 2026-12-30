package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The loops that {@link ShortLargeBlockPredictor} puts together to predict large blocks with 10 bits, and the scratch memory that they share. Every loop runs over a whole piece of a block. It calculates with
 * two pixels in the 16-bit halves of an {@code int} (or four in a {@code long}), and the C2 compiler of HotSpot turns it into SIMD code that does 8 or 16 pixels at once.<br><br>
 *
 * <b>These loops easily lose their SIMD code.</b> The pixels stay right then, but everything gets several times slower, and no test notices it. So look at the machine code after every change, for ARM and for
 * x86, and measure the whole decoder. These rules are for Java 25, and the loops depend on all of them:
 * <ol>
 *     <li>Everything in a loop has the same width. There is no conversion between {@code byte}, {@code short}, {@code int} and {@code long}. The frames are byte arrays, and views of them as {@code int} or
 *     {@code long} count as the type of the view.</li>
 *     <li>For {@code int}, everything from {@code + - *}, shifts, {@code & | ^}, min, max and abs is fine. {@code long} has no fast multiplication. Conditions and sums over an array never work.</li>
 *     <li>The array that a loop writes needs another type than the ones that it reads, so {@code byte[]} and {@code int[]} take turns. The same type only works if both use the same index. For the compiler, two
 *     different byte arrays with different offsets could overlap.</li>
 *     <li>If a loop reads one array at several positions, the compiler must not know how far they are apart, otherwise it merges loads of different rounds. That's why they come from {@link #positions}.</li>
 *     <li>A loop has space for 5 loads with a multiplication, or for about 30 operations with 4 arrays. Filters with more coefficients need several loops.</li>
 *     <li>There is one loop per method, and all of them get called from a single place that can't know which one it calls. So they never get inlined, and each one has its own profile and its own code.</li>
 *     <li>They need about 100 rounds on average, because the compiler takes the width of the vectors from the profile. So small blocks must not use them.</li>
 *     <li>Starting a loop costs 10 to 20 cycles. So it's always one loop for several rows, never one per row.</li>
 *     <li>All arrays have the size {@link #ARRAY_BYTES}, which isn't a waste of memory.</li>
 * </ol><br>
 *
 * <b>The math:</b> S is the sum of 8 pixels multiplied with the halved coefficients, up to 94116. To stay inside of 16 bits, a multiple of 4 gets taken out of both coefficients in the middle: 4 * k3 and 4 * k4,
 * with k3 + k4 = 16. The sum B of what's left is between -28644 and 28644, and the result of the first filter is {@code (S + 2) >> 2 = k3 * p3 + k4 * p4 + ((B + 2) >> 2)}. The bias of 32768 for B is 8192 after
 * the shift. So the results are between 1031 and 31721.<br>
 * The second filter would need 22 bits. So the results get split into their lower 6 bits and the 9 bits above them, and both go through the filter separately, see {@link #join}.
 */
final class ShortSubpelLoops {

    /**
     * How many ints the loops process at once. Everything that the loops for one piece need has to fit into the smallest L1 cache, which has 32 KB.
     */
    static final int PIECE = 1024;
    /** The largest block has 128x128 pixels, plus 8 more in both directions for the filters. */
    private static final int MAX_PIXELS = 136 * 136;
    /**
     * Size of all arrays. Together with their header of up to 16 bytes it's a multiple of 4096, so the same index is at the same place of a memory page in all of them. Intel processors only compare the lower 12
     * bits of addresses to find out if a load needs the data of a store that isn't done yet. With other sizes, loops that read one array and write another one would wait for stores that they have nothing to do with.
     */
    private static final int ARRAY_BYTES = (((2 * MAX_PIXELS) + 16 + 4095) & -4096) - 16;

    /** Copies a number into both halves of an int. */
    private static final int BOTH = 0x00010001;
    /** The filters multiply the bias of the first results with 64, which is 8192 again after the division. This completes it to the bias of predictions. */
    private static final int BIAS = 16384 * BOTH;
    /** Makes the sums of the lower parts positive. It's 32 after the division. */
    private static final int LOW_BIAS = 2048 * BOTH;

    // First filter
    static final int FILTER_4 = 0;
    static final int FILTER_4_AND_SPLIT = 1;
    static final int OUTER_4 = 2;
    static final int OUTER_5 = 3;
    static final int ADD_LAST = 4;
    static final int CENTER = 5;
    static final int CENTER_AND_SPLIT = 6;
    // Second filter
    static final int HIGH_4 = 7;
    static final int LOW_4 = 8;
    static final int HIGH_5 = 9;
    static final int LOW_5 = 10;
    static final int ADD_HIGH_2 = 11;
    static final int ADD_LOW_2 = 12;
    // Output
    static final int PIXELS = 13;
    static final int PIXELS_AND_LAST_ROW = 14;
    static final int PREDICTIONS = 15;
    static final int PREDICTIONS_AND_LAST_ROW = 16;
    static final int PIXELS_OF_RESULTS = 17;
    static final int PREDICTIONS_OF_RESULTS = 18;
    static final int STORE_PREDICTIONS = 19;
    static final int STORE_WHOLE_PIXELS = 20;
    static final int AVERAGE = 21;
    static final int AVERAGE_WHOLE_PIXELS = 22;
    /** All loops, with the constants above as index. */
    private static final Loop[] LOOPS = {
            ShortSubpelLoops::filter4, ShortSubpelLoops::filter4AndSplit, ShortSubpelLoops::outer4, ShortSubpelLoops::outer5, ShortSubpelLoops::addLast, ShortSubpelLoops::center, ShortSubpelLoops::centerAndSplit,
            ShortSubpelLoops::high4, ShortSubpelLoops::low4, ShortSubpelLoops::high5, ShortSubpelLoops::low5, ShortSubpelLoops::addHigh2, ShortSubpelLoops::addLow2,
            ShortSubpelLoops::pixels, ShortSubpelLoops::pixelsAndLastRow, ShortSubpelLoops::predictions, ShortSubpelLoops::predictionsAndLastRow, ShortSubpelLoops::pixelsOfResults, ShortSubpelLoops::predictionsOfResults, ShortSubpelLoops::storePredictions, ShortSubpelLoops::storeWholePixels, ShortSubpelLoops::average, ShortSubpelLoops::averageWholePixels
    };

    /** The pixels of the reference frame that the block needs, without gaps between the rows. */
    final byte[] source = new byte[ARRAY_BYTES];
    /** The results of the first filter. If there is a second one, only their higher parts. */
    private final int[] results = new int[ARRAY_BYTES / 4];
    /** The lower parts of the results. */
    private final int[] lowResults = new int[ARRAY_BYTES / 4];
    /** The output of one piece, either pixels or predictions. The second filter also collects its sums of the higher parts here. */
    final byte[] output = new byte[ARRAY_BYTES];
    /** The sums of the lower parts. */
    private final byte[] lowSums = new byte[ARRAY_BYTES];

    // Parameters for the next loops
    /** The coefficients of the filter. For the first filter, the two in the middle are without the part that {@link #left} and {@link #right} have. */
    final int[] coefficients = new int[8];
    /** Where the pixels or results for every coefficient start. In bytes for the first filter, because it reads {@link #source}, and in ints for the second one. */
    final int[] positions = new int[8];
    /** k3 and k4, see the class. */
    int left;
    int right;
    /** Gets added to the sums before the shift, for both halves of an int. */
    int rounding;
    /** Index of the first int in {@link #results} that belongs to the piece. */
    int start;
    /** The predictions of the whole block, and the index of the first long that belongs to the piece. */
    long[] block;
    int blockStart;

    /**
     * Sets {@link #coefficients}, {@link #left} and {@link #right} to a filter that runs first.
     *
     * @param filter Index of the first coefficient, see {@link SubpelFilters#index}.
     * @param rounding Gets added to S: 2 if there is another step behind this one, or 32 for finished pixels.
     */
    void setFirstFilter(int filter, int rounding) {
        this.setSecondFilter(filter, 0);
        this.left = this.coefficients[3] >> 2;
        this.right = 16 - this.left;
        this.coefficients[3] -= 4 * this.left;
        this.coefficients[4] -= 4 * this.right;
        this.rounding = (32768 + rounding) * BOTH;
    }

    /**
     * Sets {@link #coefficients} to a filter that runs after another one.
     *
     * @param rounding Gets added to the sum of the filter: 32 for predictions, or 512 for finished pixels.
     */
    void setSecondFilter(int filter, int rounding) {
        for (int i = 0; i < 8; i++) this.coefficients[i] = SubpelFilters.COEFFICIENTS[filter + i];
        this.rounding = (rounding * BOTH) + LOW_BIAS;
    }

    /**
     * Runs a loop.
     *
     * @param loop One of the constants. The compiler doesn't know the content of the array, so it can't inline the loop, not even if this one is a constant.
     * @param count Number of ints, which have two pixels each. Always even.
     */
    void run(int loop, int count) {
        LOOPS[loop].run(this, count);
    }

    private static int get(byte[] array, int index) {
        return (int) INTS.get(array, index);
    }

    private static void set(byte[] array, int index, int value) {
        INTS.set(array, index, value);
    }

    // First filter, or the only one. The input is source, and the output goes into results (and lowResults).

    /**
     * The result of the first filter plus 8192.
     *
     * @param sum B with the bias of 32768 and the rounding.
     */
    private static int result(int sum, int p3, int p4, int left, int right) {
        return ((sum >>> 2) & (0x3FFF * BOTH)) + (p3 * left) + (p4 * right);
    }

    /** Everything for the coefficients 2 to 5. */
    private static void filter4(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        filter4(state.source, p[2], p[3], p[4], p[5], state.results, state.start, count, c[2], c[3], c[4], c[5], state.left, state.right, state.rounding);
    }

    private static void filter4(byte[] source, int p2, int p3, int p4, int p5, int[] results, int start, int count, int c2, int c3, int c4, int c5, int left, int right, int rounding) {
        for (int i = 0; i < count; i++) {
            int a = get(source, p3 + (4 * i));
            int b = get(source, p4 + (4 * i));
            results[start + i] = result((get(source, p2 + (4 * i)) * c2) + (a * c3) + (b * c4) + (get(source, p5 + (4 * i)) * c5) + rounding, a, b, left, right);
        }
    }

    /** The same for a second filter, so with the results in two parts. */
    private static void filter4AndSplit(ShortSubpelLoops state, int count) {
        filter4(state, count);
        split(state.results, state.lowResults, state.start, count);
    }

    private static void split(int[] results, int[] lowResults, int start, int count) {
        for (int i = 0; i < count; i++) {
            int result = results[start + i];
            results[start + i] = high(result);
            lowResults[start + i] = low(result);
        }
    }

    private static int high(int result) {
        return (result >>> 6) & (0x01FF * BOTH);
    }

    private static int low(int result) {
        return result & (0x003F * BOTH);
    }

    /** Only the sum for the coefficients 1, 2, 5 and 6. */
    private static void outer4(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        outer4(state.source, p[1], p[2], p[5], p[6], state.results, state.start, count, c[1], c[2], c[5], c[6], state.rounding);
    }

    private static void outer4(byte[] source, int p1, int p2, int p5, int p6, int[] results, int start, int count, int c1, int c2, int c5, int c6, int rounding) {
        for (int i = 0; i < count; i++) {
            results[start + i] = (get(source, p1 + (4 * i)) * c1) + (get(source, p2 + (4 * i)) * c2) + (get(source, p5 + (4 * i)) * c5) + (get(source, p6 + (4 * i)) * c6) + rounding;
        }
    }

    /** Only the sum for the coefficients 0, 1, 2, 5 and 6. */
    private static void outer5(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        outer5(state.source, p[0], p[1], p[2], p[5], p[6], state.results, state.start, count, c[0], c[1], c[2], c[5], c[6], state.rounding);
    }

    private static void outer5(byte[] source, int p0, int p1, int p2, int p5, int p6, int[] results, int start, int count, int c0, int c1, int c2, int c5, int c6, int rounding) {
        for (int i = 0; i < count; i++) {
            results[start + i] = (get(source, p0 + (4 * i)) * c0) + (get(source, p1 + (4 * i)) * c1) + (get(source, p2 + (4 * i)) * c2) + (get(source, p5 + (4 * i)) * c5) + (get(source, p6 + (4 * i)) * c6) + rounding;
        }
    }

    /** Adds the coefficient 7 to the output of {@link #outer5}. */
    private static void addLast(ShortSubpelLoops state, int count) {
        byte[] source = state.source;
        int[] results = state.results;
        int position = state.positions[7];
        int coefficient = state.coefficients[7];
        int start = state.start;
        for (int i = 0; i < count; i++) {
            results[start + i] = results[start + i] + (get(source, position + (4 * i)) * coefficient);
        }
    }

    /** Adds the coefficients 3 and 4 to the output of the loops for the outer ones. */
    private static void center(ShortSubpelLoops state, int count) {
        byte[] source = state.source;
        int[] results = state.results;
        int p3 = state.positions[3], p4 = state.positions[4], c3 = state.coefficients[3], c4 = state.coefficients[4], left = state.left, right = state.right;
        int start = state.start;
        for (int i = 0; i < count; i++) {
            int a = get(source, p3 + (4 * i));
            int b = get(source, p4 + (4 * i));
            results[start + i] = result(results[start + i] + (a * c3) + (b * c4), a, b, left, right);
        }
    }

    /** The same for a second filter, so with the results in two parts. */
    private static void centerAndSplit(ShortSubpelLoops state, int count) {
        byte[] source = state.source;
        int[] results = state.results;
        int[] lowResults = state.lowResults;
        int p3 = state.positions[3], p4 = state.positions[4], c3 = state.coefficients[3], c4 = state.coefficients[4], left = state.left, right = state.right;
        int start = state.start;
        for (int i = 0; i < count; i++) {
            int a = get(source, p3 + (4 * i));
            int b = get(source, p4 + (4 * i));
            int result = result(results[start + i] + (a * c3) + (b * c4), a, b, left, right);
            results[start + i] = high(result);
            lowResults[start + i] = low(result);
        }
    }

    // Second filter. The input is results and lowResults, and the output are the sums of both, in output and lowSums.

    private static void high4(ShortSubpelLoops state, int count) {
        column4(state.results, state.positions, state.coefficients, state.output, count, BIAS);
    }

    private static void low4(ShortSubpelLoops state, int count) {
        column4(state.lowResults, state.positions, state.coefficients, state.lowSums, count, state.rounding);
    }

    /** The sums for the coefficients 2 to 5. */
    private static void column4(int[] rows, int[] p, int[] c, byte[] sums, int count, int bias) {
        int p2 = p[2], p3 = p[3], p4 = p[4], p5 = p[5], c2 = c[2], c3 = c[3], c4 = c[4], c5 = c[5];
        for (int i = 0; i < count; i++) {
            set(sums, 4 * i, (rows[p2 + i] * c2) + (rows[p3 + i] * c3) + (rows[p4 + i] * c4) + (rows[p5 + i] * c5) + bias);
        }
    }

    private static void high5(ShortSubpelLoops state, int count) {
        column5(state.results, state.positions, state.coefficients, state.output, count, BIAS);
    }

    private static void low5(ShortSubpelLoops state, int count) {
        column5(state.lowResults, state.positions, state.coefficients, state.lowSums, count, state.rounding);
    }

    /** The sums for the coefficients 1 to 5. The loops for the output add the coefficient 6. */
    private static void column5(int[] rows, int[] p, int[] c, byte[] sums, int count, int bias) {
        int p1 = p[1], p2 = p[2], p3 = p[3], p4 = p[4], p5 = p[5], c1 = c[1], c2 = c[2], c3 = c[3], c4 = c[4], c5 = c[5];
        for (int i = 0; i < count; i++) {
            set(sums, 4 * i, (rows[p1 + i] * c1) + (rows[p2 + i] * c2) + (rows[p3 + i] * c3) + (rows[p4 + i] * c4) + (rows[p5 + i] * c5) + bias);
        }
    }

    private static void addHigh2(ShortSubpelLoops state, int count) {
        addColumn2(state.results, state.positions, state.coefficients, state.output, count);
    }

    private static void addLow2(ShortSubpelLoops state, int count) {
        addColumn2(state.lowResults, state.positions, state.coefficients, state.lowSums, count);
    }

    /** Adds the coefficients 0 and 7 to the sums. */
    private static void addColumn2(int[] rows, int[] p, int[] c, byte[] sums, int count) {
        int p0 = p[0], p7 = p[7], c0 = c[0], c7 = c[7];
        for (int i = 0; i < count; i++) {
            set(sums, 4 * i, get(sums, 4 * i) + (rows[p0 + i] * c0) + (rows[p7 + i] * c7));
        }
    }

    // Output. Everything goes into output first, because the rows of a frame have gaps between them.

    /**
     * Puts the sums of the second filter together. H and L are the sums of the higher and lower parts, so the whole sum is 64 * H + L, and the prediction is H + ((L + 32) >> 6). For pixels, the rounding is 512
     * instead of 32, and {@link #clip} drops 4 more bits. L is between -1764 and 5796.
     */
    private static int join(int high, int low) {
        return high + ((low >>> 6) & (0x03FF * BOTH)) - (32 * BOTH);
    }

    /**
     * Turns {@code 16 * pixel + 24576} into pixels from 0 to 1023.
     */
    private static int clip(int value) {
        return Math.max(0, Math.min(1023, ((value & 0xFFFF) >>> 4) - 1536)) | (Math.max(0, Math.min(1023, (value >>> 20) - 1536)) << 16);
    }

    private static void pixels(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        byte[] lowSums = state.lowSums;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, clip(join(get(output, 4 * i), get(lowSums, 4 * i))));
        }
    }

    private static void predictions(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        byte[] lowSums = state.lowSums;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, join(get(output, 4 * i), get(lowSums, 4 * i)));
        }
    }

    /** Adds the coefficient 6 to the sums first. It fits into the same loop, so it doesn't need two more. */
    private static void pixelsAndLastRow(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        byte[] lowSums = state.lowSums;
        int[] results = state.results;
        int[] lowResults = state.lowResults;
        int position = state.positions[6];
        int coefficient = state.coefficients[6];
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, clip(join(get(output, 4 * i) + (results[position + i] * coefficient), get(lowSums, 4 * i) + (lowResults[position + i] * coefficient))));
        }
    }

    /** The same for predictions. */
    private static void predictionsAndLastRow(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        byte[] lowSums = state.lowSums;
        int[] results = state.results;
        int[] lowResults = state.lowResults;
        int position = state.positions[6];
        int coefficient = state.coefficients[6];
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, join(get(output, 4 * i) + (results[position + i] * coefficient), get(lowSums, 4 * i) + (lowResults[position + i] * coefficient)));
        }
    }

    /** The output of blocks without a second filter. */
    private static void pixelsOfResults(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        int[] results = state.results;
        int start = state.start;
        int bias = state.rounding;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, clip(results[start + i] + bias));
        }
    }

    private static void predictionsOfResults(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        int[] results = state.results;
        int start = state.start;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, results[start + i] + BIAS);
        }
    }

    private static long wholePixels(byte[] output, int index) {
        return ((long) LONGS.get(output, index) << 4) + ShortPixelLanes.PREDICTION_BIASES;
    }

    /**
     * The pixels of the average of two predictions. It rounds down two times, which only loses bits that don't belong to the pixel, as soon as the rounding is in there: (a + b + 16) >> 5 is the same as
     * ((((a + b) >> 1) + 8) >> 1) >> 3.
     */
    private static long averagePixels(long a, long b) {
        long half = ((ShortPixelLanes.average(a, b) + (8 * ShortLanes.LANES)) >>> 1) & ShortPixelLanes.LOW_15;
        return (ShortLanes.clamp(half + ((32768 - (ShortPixelLanes.PREDICTION_BIAS / 2)) * ShortLanes.LANES), 8191 * ShortLanes.LANES) >>> 3) & (1023 * ShortLanes.LANES);
    }

    /** Copies the predictions from output to their place in the block. */
    private static void storePredictions(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        long[] block = state.block;
        int start = state.blockStart;
        for (int i = 0; i < (count >> 1); i++) {
            block[start + i] = (long) LONGS.get(output, 8 * i);
        }
    }

    /** The same for a block without fractions, so output has whole pixels. */
    private static void storeWholePixels(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        long[] block = state.block;
        int start = state.blockStart;
        for (int i = 0; i < (count >> 1); i++) {
            block[start + i] = wholePixels(output, 8 * i);
        }
    }

    /** Turns the predictions in output into the pixels of the average with the ones of the block. */
    private static void average(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        long[] block = state.block;
        int start = state.blockStart;
        for (int i = 0; i < (count >> 1); i++) {
            LONGS.set(output, 8 * i, averagePixels((long) LONGS.get(output, 8 * i), block[start + i]));
        }
    }

    /** The same for a block without fractions, so output has whole pixels. */
    private static void averageWholePixels(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        long[] block = state.block;
        int start = state.blockStart;
        for (int i = 0; i < (count >> 1); i++) {
            LONGS.set(output, 8 * i, averagePixels(wholePixels(output, 8 * i), block[start + i]));
        }
    }

    private interface Loop {

        /** @param count Number of ints. */
        void run(ShortSubpelLoops state, int count);

    }

}
