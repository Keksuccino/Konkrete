package de.keksuccino.persephone.media.video.vpx;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;

/**
 * The loops that {@link ShortLargeBlockPredictor} puts together to filter large blocks with 10 bits, and the scratch memory that they share. Every loop runs over a whole block. It calculates with two pixels in the
 * 16-bit halves of an {@code int}, and the C2 compiler of HotSpot turns it into SIMD code. {@link ShortSubpelFilters} explains the math, with T and Q.<br><br>
 *
 * <b>These loops easily lose their SIMD code.</b> The pixels stay right then, but everything gets several times slower, and no test notices it. So look at the machine code after every change, for ARM and for x86,
 * and measure the whole decoder. The loops depend on these rules, which are for Java 25:
 * <ol>
 *     <li>Everything in a loop has the same width, so there are only {@code int} calculations. The views of byte arrays as {@code int} count as {@code int}.</li>
 *     <li>The array that a loop writes needs another type than the ones that it reads, or all of them need the same index. A different start position is enough to break this. That's why {@code byte[]} and
 *     {@code int[]} take turns: {@link #source}, {@link #results}, {@link #output}.</li>
 *     <li>The compiler must not know how far the pixels of a filter are apart, otherwise it merges loads of different rounds. So the loops get {@link #positions} and {@link #coefficients} as parameters.</li>
 *     <li>It has to know that the positions aren't negative, so it can check all of them once in front of the loop. That's what the {@code & 0xFFFF} does, which never changes them.</li>
 *     <li>A loop has space for about 5 loads with a multiplication, so every filter needs two loops. Clipping doesn't fit in there either. The second loop only finds out if it's necessary.</li>
 *     <li>There is one loop per method, and all of them get called from a single place that can't know which one it calls. So they never get inlined, and each one has its own profile and its own code.</li>
 *     <li>They need about 100 rounds on average, because the compiler takes the width of the vectors from the profile. So small blocks must not use them.</li>
 * </ol>
 */
final class ShortSubpelLoops {

    /** A filter for rows writes up to this many useless pixels behind every row. It keeps the size of a row a multiple of 8. */
    static final int ROW_PADDING = 8;
    /** How many more rows than the height of the block a vertical filter reads. */
    static final int MORE_ROWS = 7;
    /** The largest block has 64x64 pixels. */
    private static final int MAX_PIXELS = (64 + ROW_PADDING) * (64 + MORE_ROWS);
    /**
     * Size of all arrays. Together with a header of 16 bytes, it's a multiple of 4096, so the same index is at the same place of a memory page in all of them. Intel processors only compare the lower 12 bits of
     * addresses to find out if a load needs the data of a store that isn't done yet. With other sizes, loops that read one array and write another one could wait for stores that they have nothing to do with.
     */
    private static final int ARRAY_BYTES = (((2 * MAX_PIXELS) + 16 + 4095) & -4096) - 16;

    /** Copies a number into both halves of an int. */
    private static final int BOTH = 0x00010001;
    /** The top bit of a T is only set if its pixel needs clipping. */
    private static final int TOP_BITS = 0x8000 * BOTH;
    private static final int QUARTERS = 0x3FFF * BOTH;
    private static final int PIXELS_MASK = 1023 * BOTH;
    /** Makes every T positive, and it's 512 after the shift. */
    private static final int BIAS = 0x4000 * BOTH;

    static final int OUTER = 0;
    static final int CENTER = 1;
    static final int PIXELS = 2;
    static final int CLIPPED_PIXELS = 3;
    static final int COLUMN_OUTER = 4;
    static final int COLUMN_CENTER = 5;
    static final int OUTPUT = 6;
    static final int CLIPPED_OUTPUT = 7;
    static final int RESULT_OUTPUT = 8;
    static final int CLIPPED_RESULT_OUTPUT = 9;
    /** All loops, with the constants above as index. */
    private static final Loop[] LOOPS = {
            ShortSubpelLoops::outer, ShortSubpelLoops::center, ShortSubpelLoops::pixels, ShortSubpelLoops::clippedPixels, ShortSubpelLoops::columnOuter, ShortSubpelLoops::columnCenter,
            ShortSubpelLoops::output, ShortSubpelLoops::clippedOutput, ShortSubpelLoops::resultOutput, ShortSubpelLoops::clippedResultOutput
    };

    /** The pixels of the reference frame that the block needs, without gaps between the rows. */
    final byte[] source = new byte[ARRAY_BYTES];
    /** Q and then T of the first filter, or its pixels if there is a second one. */
    private final int[] results = new int[ARRAY_BYTES / 4];
    /** Q and then T of the second filter, and then the finished block, without gaps between the rows. */
    final byte[] output = new byte[ARRAY_BYTES];

    /** Where the pixels for every coefficient start. In bytes for the first filter, because it reads {@link #source}, and in ints for the second one, which reads {@link #results}. */
    private final int[] positions = new int[8];
    /** c0, c1, r2, r3, r4, r5, c6, c7, and then k3 and k4. */
    private final int[] coefficients = new int[10];
    private int rounding;
    private int correction;

    /**
     * Sets the filter for the next loops.
     *
     * @param filter Index of the first coefficient, see {@link SubpelFilters#index}. Not a wide one.
     * @param step Distance between two pixels that belong to one sum, in bytes for the first filter and in ints for the second one.
     */
    void setFilter(int filter, int step) {
        int index = ShortSubpelFilters.index(filter);
        for (int i = 0; i < 8; i++) {
            this.coefficients[i] = ShortSubpelFilters.COEFFICIENTS[index + i];
            this.positions[i] = i * step;
        }
        this.coefficients[8] = ShortSubpelFilters.COEFFICIENTS[index + ShortSubpelFilters.MULTIPLES + 1];
        this.coefficients[9] = ShortSubpelFilters.COEFFICIENTS[index + ShortSubpelFilters.MULTIPLES + 2];
        this.rounding = (int) ShortSubpelFilters.rounding(filter);
        this.correction = (int) ShortSubpelFilters.correction(filter);
    }

    /**
     * Runs a filter.
     *
     * @param outer {@link #OUTER} or {@link #COLUMN_OUTER}.
     * @param count Number of ints, which have two pixels each.
     * @return If there are pixels that need clipping. Pixels in the padding count too, which is rare and only costs time.
     */
    boolean filter(int outer, int count) {
        this.run(outer, count);
        return (this.run(outer + 1, count) & TOP_BITS) != 0;
    }

    /**
     * Runs a loop. The compiler doesn't know the content of the array, so it can't inline the loop, not even if the index is a constant.
     */
    int run(int loop, int count) {
        return LOOPS[loop].run(this, count);
    }

    private static int get(byte[] array, int index) {
        return (int) INTS.get(array, index);
    }

    private static void set(byte[] array, int index, int value) {
        INTS.set(array, index, value);
    }

    /** The coefficients 0, 1, 2, 5 and 6. */
    private static int outer(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        outer(state.source, p[0] & 0xFFFF, p[1] & 0xFFFF, p[2] & 0xFFFF, p[5] & 0xFFFF, p[6] & 0xFFFF, state.results, count & 0xFFFF, c[0], c[1], c[2], c[5], c[6], state.rounding);
        return 0;
    }

    private static void outer(byte[] source, int p0, int p1, int p2, int p5, int p6, int[] results, int count, int c0, int c1, int c2, int c5, int c6, int rounding) {
        for (int i = 0; i < count; i++) {
            results[i] = (get(source, p0 + (4 * i)) * c0) + rounding + (get(source, p1 + (4 * i)) * c1) + (get(source, p2 + (4 * i)) * c2) + (get(source, p5 + (4 * i)) * c5) + (get(source, p6 + (4 * i)) * c6);
        }
    }

    /** The rest of Q, and T. */
    private static int center(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        return center(state.source, p[3] & 0xFFFF, p[4] & 0xFFFF, p[7] & 0xFFFF, state.results, count & 0xFFFF, c[3], c[4], c[7], c[8], c[9], state.correction);
    }

    private static int center(byte[] source, int p3, int p4, int p7, int[] results, int count, int r3, int r4, int c7, int k3, int k4, int correction) {
        int all = 0;
        for (int i = 0; i < count; i++) {
            int a = get(source, p3 + (4 * i));
            int b = get(source, p4 + (4 * i));
            int q = results[i] + (a * r3) + (b * r4) + (get(source, p7 + (4 * i)) * c7);
            int t = ((q >>> 2) & QUARTERS) + (a * k3) + (b * k4) + correction;
            all |= t;
            results[i] = t;
        }
        return all;
    }

    private static int pixels(ShortSubpelLoops state, int count) {
        int[] results = state.results;
        for (int i = 0; i < count; i++) {
            results[i] = (results[i] >>> 5) & PIXELS_MASK;
        }
        return 0;
    }

    private static int clippedPixels(ShortSubpelLoops state, int count) {
        int[] results = state.results;
        for (int i = 0; i < count; i++) {
            results[i] = clip(results[i]);
        }
        return 0;
    }

    /** The same as {@link #outer} for the second filter. */
    private static int columnOuter(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        columnOuter(state.results, p[0] & 0xFFFF, p[1] & 0xFFFF, p[2] & 0xFFFF, p[5] & 0xFFFF, p[6] & 0xFFFF, state.output, count & 0xFFFF, c[0], c[1], c[2], c[5], c[6], state.rounding);
        return 0;
    }

    private static void columnOuter(int[] rows, int p0, int p1, int p2, int p5, int p6, byte[] output, int count, int c0, int c1, int c2, int c5, int c6, int rounding) {
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, (rows[p0 + i] * c0) + rounding + (rows[p1 + i] * c1) + (rows[p2 + i] * c2) + (rows[p5 + i] * c5) + (rows[p6 + i] * c6));
        }
    }

    private static int columnCenter(ShortSubpelLoops state, int count) {
        int[] p = state.positions;
        int[] c = state.coefficients;
        return columnCenter(state.results, p[3] & 0xFFFF, p[4] & 0xFFFF, p[7] & 0xFFFF, state.output, count & 0xFFFF, c[3], c[4], c[7], c[8], c[9], state.correction);
    }

    private static int columnCenter(int[] rows, int p3, int p4, int p7, byte[] output, int count, int r3, int r4, int c7, int k3, int k4, int correction) {
        int all = 0;
        for (int i = 0; i < count; i++) {
            int a = rows[p3 + i];
            int b = rows[p4 + i];
            int q = get(output, 4 * i) + (a * r3) + (b * r4) + (rows[p7 + i] * c7);
            int t = ((q >>> 2) & QUARTERS) + (a * k3) + (b * k4) + correction;
            all |= t;
            set(output, 4 * i, t);
        }
        return all;
    }

    private static int output(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, (get(output, 4 * i) >>> 5) & PIXELS_MASK);
        }
        return 0;
    }

    private static int clippedOutput(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, clip(get(output, 4 * i)));
        }
        return 0;
    }

    /** Without a second filter, the pixels of the first one are the finished ones. */
    private static int resultOutput(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        int[] results = state.results;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, (results[i] >>> 5) & PIXELS_MASK);
        }
        return 0;
    }

    private static int clippedResultOutput(ShortSubpelLoops state, int count) {
        byte[] output = state.output;
        int[] results = state.results;
        for (int i = 0; i < count; i++) {
            set(output, 4 * i, clip(results[i]));
        }
        return 0;
    }

    /**
     * Turns two T into pixels from 0 to 1023. If the lower one is negative, it takes 1 from the upper one, and the bias gives that back.
     */
    private static int clip(int t) {
        t += BIAS;
        return Math.max(0, Math.min(1023, ((t & 0xFFFF) >>> 5) - 512)) | (Math.max(0, Math.min(1023, (t >>> 21) - 512)) << 16);
    }

    private interface Loop {

        int run(ShortSubpelLoops state, int count);

    }

}
