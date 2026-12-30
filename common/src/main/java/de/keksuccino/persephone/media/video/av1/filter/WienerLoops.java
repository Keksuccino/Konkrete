package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;

/**
 * The loops that {@link WienerFilter} puts together, and the scratch memory that they share. Every loop runs over many rows at once, and the C2 compiler of HotSpot turns it into SIMD code. One object per
 * thread.<br><br>
 *
 * <b>The math:</b> An {@code int} has two pixels, the left one in the lower 16 bits. The sum of 7 pixels multiplied with their taps needs more than 16 bits, so every pixel gets a sum of its own:
 * <pre>{@code
 *     right = sum((pixels >>> 16) * tap)
 *     both = sum(pixels * tap) = left + (right << 16)
 *     left = both - (right << 16)
 * }</pre>
 * The sum of both can overflow, but the overflow is exactly the part of the right pixel that gets subtracted again. So the results are always right, for all taps that are possible and for all bit depths. Pixels with
 * the same tap get added first. These sums still fit into 16 bits, because the pixels have 12 bits at most, and the values between the two passes 15.<br><br>
 *
 * <b>These loops easily lose their SIMD code.</b> The pixels stay right then, but everything gets several times slower, and no test notices it. So look at the machine code after every change, for ARM and for x86,
 * and measure the whole decoder. The loops depend on these rules, which are for Java 25:
 * <ol>
 *     <li>Everything in a loop is an {@code int}. The views of byte arrays count as that too.</li>
 *     <li>The array that a loop writes needs another type than the ones that it reads, so {@code byte[]} and {@code int[]} take turns. The same type only works if both use the same index, or if the distance between
 *     them is a constant. That's why {@link #pixels} and {@link #results} have several parts instead of being several arrays.</li>
 *     <li>The compiler must not know how far the pixels of a filter are apart, otherwise it merges loads of different rounds. So their {@link #positions} come from memory.</li>
 *     <li>A loop must have at most 60 nodes in the compiler, which is only enough for 5 loads if every pixel needs its own sum. Positions and the number of rounds have to be {@code char} for that. Then the compiler
 *     knows that no index can overflow, and calculates the addresses in front of the loop. That's also why 7 taps need a second loop for the outer two pixels.</li>
 *     <li>A sum must not start with two products. The compiler sorts the parts of a sum. If two of them look the same, it can do that differently in different rounds, and then the vectors are only half as wide. So the
 *     rounding is always the second part. It also has to be a variable, because constants get moved to the end.</li>
 *     <li>There is one loop per method, and all of them get called from a single place that can't know which one it calls. So they never get inlined, and each one has its own profile and its own code.</li>
 *     <li>They need about 100 rounds on average, because the compiler takes the width of the vectors from the profile. Starting a loop takes time too. So they always run over several rows.</li>
 * </ol>
 */
final class WienerLoops {

    /** Size of one part of {@link #pixels} and {@link #results} in bytes. */
    static final int PART = 8192;
    /** Index of the even and of the odd pixels in {@link #pixels}, see {@link #SEPARATE_PIXELS}. */
    static final int EVEN_PIXELS = PART;
    static final int ODD_PIXELS = 2 * PART;
    /** Index of the results for the odd pixels in {@link #results}. The ones for the even pixels are at the start. */
    static final int ODD_RESULTS = PART;
    /** Distance between the two sums that {@link #START_COLUMNS_7} writes. */
    private static final int SECOND_SUMS = PART;
    /** Index of the filtered rows of the odd pixels in {@link #rows}. The ones of the even pixels are at the start. */
    static final int ODD_ROWS = 2048;
    /** Gets added to the values between the passes while they get clamped, so none of them is negative. They are never below -3325. */
    private static final int CLAMP_BIAS = 4096;
    /** Copies a number into both halves of an int. */
    private static final int BOTH = 0x00010001;

    /** Only for one byte per pixel: splits the pixels at the start of {@link #pixels} into the ones at even and at odd positions, with 16 bits each. */
    static final int SEPARATE_PIXELS = 0;
    /**
     * The horizontal pass for pixels with 8 bits, for 5 taps and for 7. Both pixels of an int are a single sum here, because their results fit into 16 bits. But that's only the case as long as the negative taps add up
     * to -64 or more. The results are (128 + 64) * 255 at most and -64 * 255 at least then.
     */
    static final int BYTE_ROWS_5 = 1;
    static final int BYTE_ROWS_7 = 2;
    /** The horizontal pass. With 7 taps, {@link #START_ROWS_7} has to calculate the products of the outer two pixels first. The versions for 12 bits have another shift. */
    static final int START_ROWS_7 = 3;
    static final int ROWS_5 = 4;
    static final int ROWS_7 = 5;
    static final int ROWS_5_12_BITS = 6;
    static final int ROWS_7_12_BITS = 7;
    /** Limits the results of the horizontal pass to 0 to {@link #maxValue}. */
    static final int CLAMP_ROWS = 8;
    /** The vertical pass, including the clamp to 0 to {@link #maxValue}. It's the same as the horizontal one apart from that. */
    static final int START_COLUMNS_7 = 9;
    static final int COLUMNS_5 = 10;
    static final int COLUMNS_7 = 11;
    static final int COLUMNS_5_12_BITS = 12;
    static final int COLUMNS_7_12_BITS = 13;
    /** Only for one byte per pixel: puts the results of the even and the odd pixels together. */
    static final int JOIN_RESULTS = 14;
    /** All loops, with the constants above as index. */
    private static final Loop[] LOOPS = {
            WienerLoops::separatePixels, WienerLoops::filterByteRows5, WienerLoops::filterByteRows7,
            WienerLoops::startRows7, loops -> filterRows5(loops, 3), loops -> filterRows7(loops, 3), loops -> filterRows5(loops, 5), loops -> filterRows7(loops, 5), WienerLoops::clampRows,
            WienerLoops::startColumns7, loops -> filterColumns5(loops, 11), loops -> filterColumns7(loops, 11), loops -> filterColumns5(loops, 9), loops -> filterColumns7(loops, 9), WienerLoops::joinResults
    };

    // All arrays are a multiple of 4096 bytes long, together with their header of up to 16 bytes. So the same index is at the same place of a memory page in all of them. Intel processors only compare the lower 12 bits
    // of addresses to find out if a load needs the data of a store that isn't done yet. With other sizes, loops that read one array and write another one could wait for stores that they have nothing to do with

    /** The rows of the source without gaps between them. */
    final byte[] pixels = new byte[(3 * PART) - 16];
    /** The rows after the horizontal pass. The values are the ones of the specification plus an offset that makes all of them positive. */
    final int[] rows = new int[(2 * ODD_ROWS) - 4];
    /** The second sums of {@link #START_ROWS_7}, at the same index as the first ones in {@link #rows}. */
    private final int[] secondSums = new int[this.rows.length];
    /** The pixels after the vertical pass. */
    final byte[] results = new byte[(3 * PART) - 16];

    // Parameters for the next loops
    /** Where the pixels for each of the 7 taps start: in bytes for the horizontal pass, which reads {@link #pixels}, and in ints for the vertical one, which reads {@link #rows}. */
    final char[] positions = new char[7];
    /** Index of the first value that gets written, in ints for the horizontal pass and in bytes for the vertical one. */
    char target;
    /** Number of ints. */
    char count;
    int maxValue;
    // The taps from the outermost one to the one in the center
    private int tap0;
    private int tap1;
    private int tap2;
    private int tap3;
    /** Gets added to every sum. */
    private int rounding;
    /** The same for the sum of both pixels. */
    private int roundings;

    /**
     * Sets the taps of the next pass.
     *
     * @param unit A unit of {@link RestorationInfo}.
     * @param firstTap Number of the parameter with the outermost tap.
     * @param rounding Gets added to every sum.
     */
    void setTaps(long unit, int firstTap, int rounding) {
        this.tap0 = RestorationInfo.parameter(unit, firstTap);
        this.tap1 = RestorationInfo.parameter(unit, firstTap + 1);
        this.tap2 = RestorationInfo.parameter(unit, firstTap + 2);
        this.tap3 = 128 - (2 * (this.tap0 + this.tap1 + this.tap2));
        this.rounding = rounding;
        this.roundings = rounding * BOTH;
    }

    /** Runs a loop. That's the only place that calls them, and it has to stay like that. */
    void run(int loop) {
        LOOPS[loop].run(this);
    }

    private static int get(byte[] array, int index) {
        return (int) INTS.get(array, index);
    }

    private static void separatePixels(WienerLoops loops) {
        byte[] pixels = loops.pixels;
        int count = loops.count;
        for (int i = 0; i < count; i++) {
            int bytes = get(pixels, 4 * i);
            INTS.set(pixels, EVEN_PIXELS + (4 * i), bytes & 0x00FF00FF);
            INTS.set(pixels, ODD_PIXELS + (4 * i), (bytes >>> 8) & 0x00FF00FF);
        }
    }

    private static void filterByteRows5(WienerLoops loops) {
        byte[] pixels = loops.pixels;
        int[] rows = loops.rows;
        char[] positions = loops.positions;
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int target = loops.target;
        int count = loops.count;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        int roundings = loops.roundings;
        for (int i = 0; i < count; i++) {
            int outer = get(pixels, p1 + (4 * i)) + get(pixels, p5 + (4 * i));
            int inner = get(pixels, p2 + (4 * i)) + get(pixels, p4 + (4 * i));
            int center = get(pixels, p3 + (4 * i));
            rows[target + i] = (((outer * tap1) + roundings + (inner * tap2) + (center * tap3)) >>> 3) & 0x1FFF1FFF;
        }
    }

    private static void filterByteRows7(WienerLoops loops) {
        byte[] pixels = loops.pixels;
        int[] rows = loops.rows;
        char[] positions = loops.positions;
        int p0 = positions[0];
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int p6 = positions[6];
        int target = loops.target;
        int count = loops.count;
        int tap0 = loops.tap0;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        int roundings = loops.roundings;
        for (int i = 0; i < count; i++) {
            int outermost = get(pixels, p0 + (4 * i)) + get(pixels, p6 + (4 * i));
            int outer = get(pixels, p1 + (4 * i)) + get(pixels, p5 + (4 * i));
            int inner = get(pixels, p2 + (4 * i)) + get(pixels, p4 + (4 * i));
            int center = get(pixels, p3 + (4 * i));
            rows[target + i] = (((outermost * tap0) + roundings + (outer * tap1) + (inner * tap2) + (center * tap3)) >>> 3) & 0x1FFF1FFF;
        }
    }

    private static void startRows7(WienerLoops loops) {
        byte[] pixels = loops.pixels;
        int[] rows = loops.rows;
        int[] secondSums = loops.secondSums;
        char[] positions = loops.positions;
        int p0 = positions[0];
        int p6 = positions[6];
        int target = loops.target;
        int count = loops.count;
        int tap0 = loops.tap0;
        int rounding = loops.rounding;
        int roundings = loops.roundings;
        for (int i = 0; i < count; i++) {
            int outermost = get(pixels, p0 + (4 * i)) + get(pixels, p6 + (4 * i));
            rows[target + i] = (outermost * tap0) + roundings;
            secondSums[target + i] = ((outermost >>> 16) * tap0) + rounding;
        }
    }

    private static void filterRows5(WienerLoops loops, int shift) {
        byte[] pixels = loops.pixels;
        int[] rows = loops.rows;
        char[] positions = loops.positions;
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int target = loops.target;
        int count = loops.count;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        int rounding = loops.rounding;
        int roundings = loops.roundings;
        for (int i = 0; i < count; i++) {
            int outer = get(pixels, p1 + (4 * i)) + get(pixels, p5 + (4 * i));
            int inner = get(pixels, p2 + (4 * i)) + get(pixels, p4 + (4 * i));
            int center = get(pixels, p3 + (4 * i));
            int right = ((outer >>> 16) * tap1) + rounding + ((inner >>> 16) * tap2) + ((center >>> 16) * tap3);
            int left = (outer * tap1) + roundings + (inner * tap2) + (center * tap3) - (right << 16);
            rows[target + i] = (left >> shift) + ((right >> shift) << 16);
        }
    }

    /** The target already has the sums of both pixels with the rounding and the products of the outermost pixels. */
    private static void filterRows7(WienerLoops loops, int shift) {
        byte[] pixels = loops.pixels;
        int[] rows = loops.rows;
        int[] secondSums = loops.secondSums;
        char[] positions = loops.positions;
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int target = loops.target;
        int count = loops.count;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        for (int i = 0; i < count; i++) {
            int outer = get(pixels, p1 + (4 * i)) + get(pixels, p5 + (4 * i));
            int inner = get(pixels, p2 + (4 * i)) + get(pixels, p4 + (4 * i));
            int center = get(pixels, p3 + (4 * i));
            int right = ((outer >>> 16) * tap1) + secondSums[target + i] + ((inner >>> 16) * tap2) + ((center >>> 16) * tap3);
            int left = (outer * tap1) + rows[target + i] + (inner * tap2) + (center * tap3) - (right << 16);
            rows[target + i] = (left >> shift) + ((right >> shift) << 16);
        }
    }

    private static void clampRows(WienerLoops loops) {
        int[] rows = loops.rows;
        int target = loops.target;
        int count = loops.count;
        int max = CLAMP_BIAS + loops.maxValue;
        for (int i = 0; i < count; i++) {
            // If the left value is negative, it borrowed from the right one. Adding the bias takes that back
            int values = rows[target + i] + (CLAMP_BIAS * BOTH);
            int left = Math.max(CLAMP_BIAS, Math.min(max, values & 0xFFFF));
            int right = Math.max(CLAMP_BIAS, Math.min(max, values >>> 16));
            rows[target + i] = left + (right << 16) - (CLAMP_BIAS * BOTH);
        }
    }

    private static void startColumns7(WienerLoops loops) {
        int[] rows = loops.rows;
        byte[] results = loops.results;
        char[] positions = loops.positions;
        int p0 = positions[0];
        int p6 = positions[6];
        int target = loops.target;
        int count = loops.count;
        int tap0 = loops.tap0;
        int rounding = loops.rounding;
        int roundings = loops.roundings;
        for (int i = 0; i < count; i++) {
            int outermost = rows[p0 + i] + rows[p6 + i];
            INTS.set(results, target + (4 * i), (outermost * tap0) + roundings);
            INTS.set(results, SECOND_SUMS + target + (4 * i), ((outermost >>> 16) * tap0) + rounding);
        }
    }

    private static void filterColumns5(WienerLoops loops, int shift) {
        int[] rows = loops.rows;
        byte[] results = loops.results;
        char[] positions = loops.positions;
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int target = loops.target;
        int count = loops.count;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        int rounding = loops.rounding;
        int roundings = loops.roundings;
        int maxValue = loops.maxValue;
        for (int i = 0; i < count; i++) {
            int outer = rows[p1 + i] + rows[p5 + i];
            int inner = rows[p2 + i] + rows[p4 + i];
            int center = rows[p3 + i];
            int right = ((outer >>> 16) * tap1) + rounding + ((inner >>> 16) * tap2) + ((center >>> 16) * tap3);
            int left = (outer * tap1) + roundings + (inner * tap2) + (center * tap3) - (right << 16);
            INTS.set(results, target + (4 * i), Math.max(0, Math.min(maxValue, left >> shift)) + (Math.max(0, Math.min(maxValue, right >> shift)) << 16));
        }
    }

    /** The target already has the sums of both pixels with the rounding and the products of the outermost pixels. */
    private static void filterColumns7(WienerLoops loops, int shift) {
        int[] rows = loops.rows;
        byte[] results = loops.results;
        char[] positions = loops.positions;
        int p1 = positions[1];
        int p2 = positions[2];
        int p3 = positions[3];
        int p4 = positions[4];
        int p5 = positions[5];
        int target = loops.target;
        int count = loops.count;
        int tap1 = loops.tap1;
        int tap2 = loops.tap2;
        int tap3 = loops.tap3;
        int maxValue = loops.maxValue;
        for (int i = 0; i < count; i++) {
            int outer = rows[p1 + i] + rows[p5 + i];
            int inner = rows[p2 + i] + rows[p4 + i];
            int center = rows[p3 + i];
            int right = ((outer >>> 16) * tap1) + get(results, SECOND_SUMS + target + (4 * i)) + ((inner >>> 16) * tap2) + ((center >>> 16) * tap3);
            int left = (outer * tap1) + get(results, target + (4 * i)) + (inner * tap2) + (center * tap3) - (right << 16);
            INTS.set(results, target + (4 * i), Math.max(0, Math.min(maxValue, left >> shift)) + (Math.max(0, Math.min(maxValue, right >> shift)) << 16));
        }
    }

    private static void joinResults(WienerLoops loops) {
        byte[] results = loops.results;
        int count = loops.count;
        for (int i = 0; i < count; i++) {
            INTS.set(results, 4 * i, get(results, 4 * i) | (get(results, ODD_RESULTS + (4 * i)) << 8));
        }
    }

    private interface Loop {

        void run(WienerLoops loops);

    }

}
