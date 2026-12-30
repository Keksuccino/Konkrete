package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares the kernels, which calculate several pixels at once, with the formulas for single pixels (section 8.5.1 of the specification), for all bit depths. Real videos nearly never have pixels that get close
 * to the limits of the lanes. That's why many blocks here only have the lowest and the highest ones.
 */
class IntraKernelsTest {

    /** Distance between two rows of the picture in bytes, and the position of the first byte of the block in it. */
    private static final int STRIDE = 160;
    private static final int START = (2 * STRIDE) + 24;
    private static final int ROUNDS = 100;

    private final Random random = new Random(1);
    /** Contains the block, the column on its left, and the row above it. */
    private final byte[] picture = new byte[STRIDE * 38];
    /** What the picture has to look like. */
    private final byte[] expectedPicture = new byte[STRIDE * 38];
    private int bitDepth;
    private int bytes;
    private IntraKernels kernels;
    private int size;

    private interface BlockTest {

        void run();

    }

    /** Runs a test several times for all block sizes, with other pixels every time. */
    private void forAllSizes(int bitDepth, BlockTest test) {
        this.bitDepth = bitDepth;
        this.bytes = (bitDepth == 8) ? 1 : 2;
        this.kernels = (bitDepth == 8) ? new ByteIntraKernels() : new ShortIntraKernels(bitDepth);
        for (this.size = 4; this.size <= 32; this.size *= 2) {
            for (int round = 0; round < ROUNDS; round++) {
                int kind = this.random.nextInt(4);
                for (int i = 0; i < this.picture.length; i += this.bytes) this.set(this.picture, i, this.randomPixel(kind));
                System.arraycopy(this.picture, 0, this.expectedPicture, 0, this.picture.length);
                test.run();
            }
        }
    }

    // Pixels

    private int randomPixel(int kind) {
        int maximum = (1 << this.bitDepth) - 1;
        return switch (kind) {
            case 0 -> this.random.nextInt(maximum + 1);
            case 1 -> this.random.nextBoolean() ? maximum : 0;
            case 2 -> maximum - this.random.nextInt(3);
            default -> (maximum / 2) + this.random.nextInt(20);
        };
    }

    private void set(byte[] pixels, int offset, int value) {
        pixels[offset] = (byte) value;
        if (this.bytes == 2) pixels[offset + 1] = (byte) (value >> 8);
    }

    private int get(byte[] pixels, int offset) {
        return (this.bytes == 1) ? (pixels[offset] & 255) : ((pixels[offset] & 255) | ((pixels[offset + 1] & 255) << 8));
    }

    /** aboveRow[ i ] of the specification, -1 for the corner. */
    private int above(int i) {
        return this.get(this.picture, START - STRIDE + (i * this.bytes));
    }

    /** leftCol[ i ] of the specification. */
    private int left(int i) {
        return this.get(this.picture, START - this.bytes + (i * STRIDE));
    }

    private int clip(int value) {
        return Math.max(0, Math.min(value, (1 << this.bitDepth) - 1));
    }

    /** Checks the whole picture, so also that nothing outside of the block changed. */
    private void check(String what, IntBinaryOperator expected, BlockTest kernel) {
        for (int y = 0; y < this.size; y++) {
            for (int x = 0; x < this.size; x++) this.set(this.expectedPicture, START + (y * STRIDE) + (x * this.bytes), expected.applyAsInt(x, y));
        }
        kernel.run();
        int wrong = Arrays.mismatch(this.expectedPicture, this.picture);
        if (wrong < 0) return;
        wrong &= -this.bytes;
        assertEquals(this.get(this.expectedPicture, wrong), this.get(this.picture, wrong), what + ", " + this.bitDepth + " bits, size " + this.size + ", byte " + (wrong - START));
    }

    // Tests

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void simpleModes(int bitDepth) {
        this.forAllSizes(bitDepth, () -> {
            // The kernels change the picture, but never the edges
            this.check("vertical", (x, y) -> this.above(x), () -> this.kernels.vertical(this.picture, START, STRIDE, this.size, this.picture, START - STRIDE));
            this.check("horizontal", (x, y) -> this.left(y), () -> this.kernels.horizontal(this.picture, START, STRIDE, this.size, this.picture, START - this.bytes, STRIDE));
            this.check("true motion", (x, y) -> this.clip(this.above(x) + this.left(y) - this.above(-1)), () -> this.kernels.trueMotion(this.picture, START, STRIDE, this.size, this.picture, START - STRIDE, this.picture, START - this.bytes, STRIDE));
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void average(int bitDepth) {
        this.forAllSizes(bitDepth, () -> {
            for (int edges = 0; edges < 4; edges++) {
                boolean haveAbove = (edges & 1) != 0;
                boolean haveLeft = (edges & 2) != 0;
                int sum = 0;
                for (int i = 0; i < this.size; i++) sum += (haveAbove ? this.above(i) : 0) + (haveLeft ? this.left(i) : 0);
                int count = (haveAbove ? this.size : 0) + (haveLeft ? this.size : 0);
                int value = (count == 0) ? (1 << (bitDepth - 1)) : ((sum + (count / 2)) / count);
                this.check("average " + edges, (x, y) -> value, () -> this.kernels.dc(this.picture, START, STRIDE, this.size, this.picture, START - STRIDE, this.picture, START - this.bytes, STRIDE, haveAbove, haveLeft));
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void modesWithAnAngle(int bitDepth) {
        this.forAllSizes(bitDepth, () -> {
            // The pixels around the corner: 64 is the corner, higher numbers go to the right, lower ones down. Only 4x4 blocks have their own pixels above right.
            int[] edge = new int[2 * 64 + 1];
            edge[64] = this.above(-1);
            for (int i = 0; i < 64; i++) {
                edge[65 + i] = this.above(Math.min(i, Math.max(this.size, 8) - 1));
                edge[63 - i] = this.left(Math.min(i, this.size - 1));
            }
            for (int mode = Vp9Constants.D45_PRED; mode <= Vp9Constants.D63_PRED; mode++) {
                int angle = mode;
                this.check("mode " + mode, (x, y) -> predict(angle, this.size, x, y, edge), () -> this.kernels.directional(this.picture, START, STRIDE, this.size, angle, this.picture, START - STRIDE, this.picture, START - this.bytes, STRIDE));
            }
        });
    }

    private static int predict(int mode, int size, int x, int y, int[] edge) {
        int above = 65;
        int left = 63;
        return switch (mode) {
            // The last pixel isn't an average
            case Vp9Constants.D45_PRED -> ((x + y + 2) < (2 * size)) ? average3(edge, above + x + y + 1) : edge[above + (2 * size) - 1];
            case Vp9Constants.D63_PRED -> ((y & 1) != 0) ? average3(edge, above + x + (y >> 1) + 1) : average2(edge, above + x + (y >> 1));
            case Vp9Constants.D207_PRED -> ((x & 1) != 0) ? average3(edge, left - y - (x >> 1) - 1) : average2(edge, left - y - (x >> 1) - 1);
            case Vp9Constants.D135_PRED -> average3(edge, 64 + x - y);
            case Vp9Constants.D117_PRED -> {
                int column = x - (y >> 1);
                if (column < 0) yield average3(edge, left + 2 - y + (2 * x));
                yield ((y & 1) != 0) ? average3(edge, 64 + column) : average2(edge, 64 + column);
            }
            default -> {
                int row = y - (x >> 1);
                if (row < 0) yield average3(edge, 64 + x - 1 - (2 * y));
                yield ((x & 1) != 0) ? average3(edge, 64 - row) : average2(edge, left - row);
            }
        };
    }

    private static int average2(int[] edge, int first) {
        return (edge[first] + edge[first + 1] + 1) >> 1;
    }

    private static int average3(int[] edge, int middle) {
        return (edge[middle - 1] + (2 * edge[middle]) + edge[middle + 1] + 2) >> 2;
    }

    /** What replaces pixels that don't exist: the last ones of the edge that do, or the ones around the middle of the brightness range. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void missingEdges(int bitDepth) {
        this.forAllSizes(bitDepth, () -> {
            byte[] scratch = new byte[IntraKernels.EDGE_START + (32 * this.bytes)];
            int middle = 1 << (bitDepth - 1);
            for (int available = 4; available <= this.size; available += 4) {
                for (int edges = 0; edges < 4; edges++) {
                    boolean haveAbove = (edges & 1) != 0;
                    boolean haveLeft = (edges & 2) != 0;
                    this.kernels.completeAbove(this.picture, START - STRIDE, haveAbove, haveLeft, this.size, available, scratch);
                    assertEquals(!haveAbove ? (middle - 1) : haveLeft ? this.above(-1) : (middle + 1), this.get(scratch, IntraKernels.EDGE_START - this.bytes));
                    for (int x = 0; x < Math.max(this.size, 8); x++) assertEquals(haveAbove ? this.above(Math.min(x, available - 1)) : (middle - 1), this.get(scratch, IntraKernels.EDGE_START + (x * this.bytes)));
                    this.kernels.completeLeft(this.picture, START - this.bytes, STRIDE, haveLeft, this.size, available, scratch);
                    for (int y = 0; y < this.size; y++) assertEquals(haveLeft ? this.left(Math.min(y, available - 1)) : (middle + 1), this.get(scratch, y * this.bytes));
                }
            }
        });
    }

}
