package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;
import de.keksuccino.persephone.media.video.av1.parse.BlockCommands;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares the kernels with {@link ResidualReference} for all bit depths, transform sizes and transform types. The kernels have fast code for normal blocks and slow code for coefficients that could overflow
 * the fast one, so the coefficients here go from tiny ones to the largest ones that the parser can write, and many blocks are close to the limit between both.
 */
class ResidualKernelsTest {

    /** Distance between two rows of the picture in bytes, and the position of the first byte of the block in it. */
    private static final int STRIDE = 160;
    private static final int START = (2 * STRIDE) + 16;

    private final SplittableRandom random = new SplittableRandom(1);
    private int bitDepth;
    private int bytes;
    private ResidualKernels kernels;
    private ResidualReference reference;
    private final byte[] picture = new byte[STRIDE * 68];
    /** What the picture has to look like. */
    private final byte[] expectedPicture = new byte[STRIDE * 68];
    /** The coefficients of the block, row by row, and as commands. */
    private int[] coefficients;
    private final int[] commands = new int[5 + 1024];

    private void setBitDepth(int bitDepth) {
        this.bitDepth = bitDepth;
        this.bytes = (bitDepth == 8) ? 1 : 2;
        this.kernels = (bitDepth == 8) ? new ByteResidualKernels() : new ShortResidualKernels(bitDepth);
        this.reference = new ResidualReference(bitDepth);
    }

    /** Transforms with 64 pixels only have DCT_DCT, and the ones with 32 pixels also IDTX. */
    private static boolean isAllowed(int txSize, int txType) {
        int largerSide = Math.max(Av1Tables.TX_WIDTH[txSize], Av1Tables.TX_HEIGHT[txSize]);
        return (txType == Av1Constants.DCT_DCT) || (largerSide <= 16) || ((largerSide == 32) && (txType == Av1Constants.IDTX));
    }

    private interface BlockTest {

        void run(int txSize, int txType);

    }

    private static void forAllTransforms(BlockTest test) {
        for (int txSize = 0; txSize < Av1Tables.TX_WIDTH.length; txSize++) {
            for (int txType = 0; txType < 16; txType++) {
                if (isAllowed(txSize, txType)) test.run(txSize, txType);
            }
        }
    }

    // Blocks

    /** The highest value of a coefficient, the lowest one is 1 lower. */
    private int largestCoefficient() {
        return (1 << (this.bitDepth + 7)) - 1;
    }

    private void clearCoefficients(int txSize) {
        this.coefficients = new int[Math.min(Av1Tables.TX_WIDTH[txSize], 32) * Math.min(Av1Tables.TX_HEIGHT[txSize], 32)];
    }

    /**
     * Creates coefficients in a random area at the top left corner of the block, so all short versions of the transforms get used.
     *
     * @param sum About the sum of the absolute coefficients.
     */
    private void createCoefficients(int txSize, long sum) {
        this.clearCoefficients(txSize);
        int columns = Math.min(Av1Tables.TX_WIDTH[txSize], 32);
        int usedColumns = 1 + this.random.nextInt(columns);
        int usedRows = 1 + this.random.nextInt(this.coefficients.length / columns);
        int count = 1 + this.random.nextInt(this.random.nextInt(usedColumns * usedRows) + 1);
        boolean equal = this.random.nextBoolean();
        for (int i = 0; i < count; i++) {
            long value = equal ? (sum / count) : (long) (((2.0 * sum) / count) * this.random.nextDouble());
            int limited = (int) Math.min(Math.max(value, 1L), this.largestCoefficient());
            this.coefficients[(this.random.nextInt(usedRows) * columns) + this.random.nextInt(usedColumns)] = this.random.nextBoolean() ? limited : (-limited - this.random.nextInt(2));
        }
    }

    /** Writes the coefficients in scan order. The 2D transforms go from one diagonal to the next one, and the last coefficient is always on the last of them. */
    private int writeCommands(int txSize, int position) {
        int columns = Math.min(Av1Tables.TX_WIDTH[txSize], 32);
        int count = 0;
        for (int diagonal = 0; diagonal < 64; diagonal++) {
            for (int row = 0; row <= diagonal; row++) {
                int index = (row * columns) + diagonal - row;
                if (((diagonal - row) >= columns) || (index >= this.coefficients.length) || (this.coefficients[index] == 0)) continue;
                this.commands[position + count++] = (index << BlockCommands.COEFFICIENT_POSITION_SHIFT) | (this.coefficients[index] & BlockCommands.COEFFICIENT_VALUE_MASK);
            }
        }
        return count;
    }

    private void fillPicture() {
        int maximum = (1 << this.bitDepth) - 1;
        int kind = this.random.nextInt(3);
        for (int i = 0; i < this.picture.length; i += this.bytes) {
            int value = (kind == 0) ? this.random.nextInt(maximum + 1) : (kind == 1) ? ((maximum / 2) + this.random.nextInt(9)) : this.random.nextBoolean() ? maximum : 0;
            this.set(this.picture, i, value);
            this.set(this.expectedPicture, i, value);
        }
    }

    private void set(byte[] pixels, int offset, int value) {
        pixels[offset] = (byte) value;
        if (this.bytes == 2) pixels[offset + 1] = (byte) (value >> 8);
    }

    private int get(byte[] pixels, int offset) {
        return (this.bytes == 1) ? (pixels[offset] & 255) : ((pixels[offset] & 255) | ((pixels[offset + 1] & 255) << 8));
    }

    /** Checks the whole picture, so also that nothing outside of the block changed. */
    private void check(int txSize, int txType, boolean lossless) {
        int position = this.random.nextInt(5);
        int count = this.writeCommands(txSize, position);
        if (count == 0) return;
        int width = Av1Tables.TX_WIDTH[txSize];
        int height = Av1Tables.TX_HEIGHT[txSize];
        this.fillPicture();
        int[] residual = this.reference.transform(this.coefficients, txSize, txType, lossless);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int offset = START + (y * STRIDE) + (x * this.bytes);
                this.set(this.expectedPicture, offset, Math.max(0, Math.min(this.get(this.picture, offset) + residual[(y * width) + x], (1 << this.bitDepth) - 1)));
            }
        }
        this.kernels.add(this.commands, position, count, txSize, txType, lossless, this.picture, START, STRIDE);
        int wrong = Arrays.mismatch(this.expectedPicture, this.picture);
        if (wrong < 0) return;
        wrong &= -this.bytes;
        assertEquals(this.get(this.expectedPicture, wrong), this.get(this.picture, wrong), width + "x" + height + ", type " + txType + ", " + count + " coefficients, sum " + Arrays.stream(this.coefficients).mapToLong(Math::abs).sum() + ", byte " + (wrong - START));
    }

    // Tests

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void allTransformsWithRandomCoefficients(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            for (int round = 0; round < 40; round++) {
                // Every order of magnitude gets the same number of blocks
                this.createCoefficients(txSize, 1L << this.random.nextInt(bitDepth + 14));
                this.check(txSize, txType, false);
            }
        });
    }

    /** The fast code has to stop exactly where a value could get too large for it. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void sumsAroundTheLimitOfTheFastCode(int bitDepth) {
        this.setBitDepth(bitDepth);
        int limit = 1 << Math.max(bitDepth + 5, 15);
        forAllTransforms((txSize, txType) -> {
            for (int round = 0; round < 30; round++) {
                this.createCoefficients(txSize, (long) ((limit << this.random.nextInt(4)) * (0.8 + (0.3 * this.random.nextDouble()))));
                this.check(txSize, txType, false);
            }
        });
    }

    /** All coefficients have the sign that makes one pixel as large as possible, so all of them add up. That's the worst case for a block with the same sum. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void coefficientsThatAllAddUp(int bitDepth) {
        this.setBitDepth(bitDepth);
        int limit = 1 << Math.max(bitDepth + 5, 15);
        forAllTransforms((txSize, txType) -> {
            int width = Av1Tables.TX_WIDTH[txSize];
            int height = Av1Tables.TX_HEIGHT[txSize];
            if ((width * height) > 256) return;
            int pixel = this.random.nextInt(width * height);
            int used = 1 + this.random.nextInt(width * height);
            // A single coefficient at a time shows how it changes the pixel
            boolean[] positive = new boolean[used];
            for (int i = 0; i < used; i++) {
                this.clearCoefficients(txSize);
                this.coefficients[i] = 1000;
                positive[i] = this.reference.transform(this.coefficients, txSize, txType, false)[pixel] >= 0;
            }
            for (int round = 0; round < 6; round++) {
                this.clearCoefficients(txSize);
                // From a bit below the limit of the fast code to a bit above it
                int value = (int) Math.min(((limit << (round >> 1)) * (0.94 + (0.06 * this.random.nextDouble()))) / used, this.largestCoefficient());
                for (int i = 0; i < used; i++) this.coefficients[i] = (positive[i] == ((round & 1) == 0)) ? value : -value;
                this.check(txSize, txType, false);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void singleCoefficientsOfAllSizes(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            for (int bits = 0; bits < (bitDepth + 7); bits++) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    this.clearCoefficients(txSize);
                    this.coefficients[this.random.nextBoolean() ? 0 : this.random.nextInt(this.coefficients.length)] = sign * ((1 << bits) + this.random.nextInt(1 << bits));
                    this.check(txSize, txType, false);
                }
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void losslessBlocks(int bitDepth) {
        this.setBitDepth(bitDepth);
        for (int round = 0; round < 2000; round++) {
            this.createCoefficients(Av1Constants.TX_4X4, 1L << this.random.nextInt(bitDepth + 12));
            this.check(Av1Constants.TX_4X4, Av1Constants.DCT_DCT, true);
        }
    }

    /** The largest coefficients everywhere, and values that no parser ever writes. The result of the second ones doesn't matter, but they must not break the pixels around the block or the next blocks. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void brokenCoefficientsDoNoHarm(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            this.clearCoefficients(txSize);
            for (int i = 0; i < this.coefficients.length; i++) this.coefficients[i] = this.random.nextBoolean() ? this.largestCoefficient() : (-this.largestCoefficient() - 1);
            this.check(txSize, txType, false);
            this.fillPicture();
            for (int i = 0; i < this.coefficients.length; i++) this.coefficients[i] = this.random.nextInt() >> 10;
            this.kernels.add(this.commands, 0, this.writeCommands(txSize, 0), txSize, txType, false, this.picture, START, STRIDE);
            for (int i = 0; i < this.picture.length; i++) {
                int position = i - START;
                boolean inside = (position >= 0) && ((position / STRIDE) < Av1Tables.TX_HEIGHT[txSize]) && ((position % STRIDE) < (Av1Tables.TX_WIDTH[txSize] * this.bytes));
                if (!inside) assertEquals(this.expectedPicture[i], this.picture[i]);
            }
            this.createCoefficients(txSize, 1000L);
            this.check(txSize, txType, false);
        });
    }

}
