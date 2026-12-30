package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares the kernels with {@link ResidualReference} for all bit depths, transform sizes and transform types. The specification doesn't allow blocks whose values get too large inside of the transforms, and
 * decoders can do anything with them. So only the other ones have to be right, up to the largest ones. With 12 bits, the kernels are always right.
 */
class ResidualKernelsTest {

    /** Distance between two rows of the picture in bytes, and the position of the first byte of the block in it. */
    private static final int STRIDE = 96;
    private static final int START = (2 * STRIDE) + 16;

    private final Random random = new Random(1);
    private final ResidualReference reference = new ResidualReference();
    private final byte[] picture = new byte[STRIDE * 36];
    /** What the picture has to look like. */
    private final byte[] expectedPicture = new byte[STRIDE * 36];
    private final int[] commands = new int[5 + 1024];
    private int bitDepth;
    private int bytes;
    private ResidualKernels kernels;
    /** The coefficients of the block, row by row. */
    private int[] coefficients;
    /** How many blocks got compared. */
    private int blocks;

    private void setBitDepth(int bitDepth) {
        this.bitDepth = bitDepth;
        this.bytes = (bitDepth == 8) ? 1 : 2;
        this.kernels = (bitDepth == 8) ? new ByteResidualKernels() : new ShortResidualKernels(bitDepth);
    }

    private interface BlockTest {

        void run(int txSize, int txType);

    }

    private static void forAllTransforms(BlockTest test) {
        for (int txSize = Vp9Constants.TX_4X4; txSize <= Vp9Constants.TX_32X32; txSize++) {
            // The largest size only has DCT_DCT
            for (int txType = 0; txType < ((txSize == Vp9Constants.TX_32X32) ? 1 : 4); txType++) test.run(txSize, txType);
        }
    }

    // Blocks

    /** The highest value that the specification allows for coefficients and inside of the transforms. */
    private int limit() {
        return (1 << (this.bitDepth + 7)) - 1;
    }

    /**
     * Creates coefficients in a random area at the top left corner of the block, so all short versions of the transforms get used.
     *
     * @param sum About the sum of the absolute coefficients.
     */
    private void createCoefficients(int txSize, long sum) {
        int size = 4 << txSize;
        this.coefficients = new int[size * size];
        int columns = 1 + this.random.nextInt(size);
        int rows = 1 + this.random.nextInt(size);
        int count = 1 + this.random.nextInt(this.random.nextInt(columns * rows) + 1);
        boolean equal = this.random.nextBoolean();
        for (int i = 0; i < count; i++) {
            long value = equal ? (sum / count) : (long) (((2.0 * sum) / count) * this.random.nextDouble());
            int limited = (int) Math.min(Math.max(value, 1L), this.limit());
            this.coefficients[(this.random.nextInt(rows) * size) + this.random.nextInt(columns)] = this.random.nextBoolean() ? limited : (-limited - this.random.nextInt(2));
        }
    }

    private int writeCommands(int position) {
        int count = 0;
        for (int i = 0; i < this.coefficients.length; i++) {
            if (this.coefficients[i] != 0) this.commands[position + count++] = (i << BlockCommands.COEFFICIENT_POSITION_SHIFT) | (this.coefficients[i] & BlockCommands.COEFFICIENT_VALUE_MASK);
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
        int count = this.writeCommands(position);
        if (count == 0) return;
        int size = 4 << txSize;
        long[] residual = this.reference.transform(this.coefficients, txSize + 2, txType, lossless);
        if ((this.reference.largest > this.limit()) && (this.bitDepth < 12)) return;
        this.blocks++;
        this.fillPicture();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int offset = START + (y * STRIDE) + (x * this.bytes);
                this.set(this.expectedPicture, offset, (int) Math.max(0L, Math.min(this.get(this.picture, offset) + residual[(y * size) + x], (1L << this.bitDepth) - 1L)));
            }
        }
        this.kernels.add(this.commands, position, count, txSize, txType, lossless, this.picture, START, STRIDE);
        int wrong = Arrays.mismatch(this.expectedPicture, this.picture);
        if (wrong < 0) return;
        wrong &= -this.bytes;
        assertEquals(this.get(this.expectedPicture, wrong), this.get(this.picture, wrong), size + "x" + size + ", type " + txType + ", " + count + " coefficients, largest value " + this.reference.largest + ", byte " + (wrong - START));
    }

    // Tests

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void allTransformsWithRandomCoefficients(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            for (int round = 0; round < 300; round++) {
                // Every order of magnitude gets the same number of blocks
                this.createCoefficients(txSize, 1L << this.random.nextInt(bitDepth + 11));
                this.check(txSize, txType, false);
            }
        });
        assertTrue(this.blocks > 3000);
    }

    /** All coefficients have the sign that makes one pixel as large as possible, so all of them add up to the largest value that is allowed. That's where the lanes of the kernels have no space left. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void largestValuesInsideOfTheTransforms(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            int size = 4 << txSize;
            for (int round = 0; round < 8; round++) {
                int pixel = this.random.nextInt(size * size);
                int[] positions = this.random.ints(1 + this.random.nextInt(16), 0, size * size).distinct().toArray();
                double[] shares = this.random.doubles(positions.length, 0.2, 1.0).toArray();
                // A single coefficient at a time shows how it changes the pixel
                for (int i = 0; i < positions.length; i++) {
                    this.coefficients = new int[size * size];
                    this.coefficients[positions[i]] = 10000;
                    if (this.reference.transform(this.coefficients, txSize + 2, txType, false)[pixel] < 0L) shares[i] = -shares[i];
                }
                double scale = this.limit() / Arrays.stream(shares).map(Math::abs).max().orElseThrow();
                for (int step = 0; step < 60; step++, scale *= 0.96) {
                    for (int i = 0; i < positions.length; i++) this.coefficients[positions[i]] = (int) (shares[i] * scale * (((round & 1) == 0) ? 1 : -1));
                    this.check(txSize, txType, false);
                }
            }
        });
        assertTrue(this.blocks > 2000);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void singleCoefficientsOfAllSizes(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            for (int bits = 0; bits < (bitDepth + 7); bits++) {
                for (int i = 0; i < 6; i++) {
                    this.coefficients = new int[16 << (2 * txSize)];
                    this.coefficients[(i < 2) ? 0 : this.random.nextInt(this.coefficients.length)] = (((i & 1) == 0) ? 1 : -1) * ((1 << bits) + this.random.nextInt(1 << bits));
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
            this.createCoefficients(Vp9Constants.TX_4X4, 1L << this.random.nextInt(bitDepth + 6));
            this.check(Vp9Constants.TX_4X4, Vp9Constants.DCT_DCT, true);
        }
    }

    /** Values that are too large for the transforms can give any pixels, but they must not break the pixels around the block or the next blocks. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void brokenCoefficientsDoNoHarm(int bitDepth) {
        this.setBitDepth(bitDepth);
        forAllTransforms((txSize, txType) -> {
            int size = 4 << txSize;
            for (int round = 0; round < 20; round++) {
                this.coefficients = this.random.ints(size * size).map(value -> value >> 10).toArray();
                this.fillPicture();
                this.kernels.add(this.commands, 0, this.writeCommands(0), txSize, txType, (txSize == Vp9Constants.TX_4X4) && ((round & 1) != 0), this.picture, START, STRIDE);
                for (int i = 0; i < this.picture.length; i++) {
                    int position = i - START;
                    boolean inside = (position >= 0) && ((position / STRIDE) < size) && ((position % STRIDE) < (size * this.bytes));
                    if (!inside) assertEquals(this.expectedPicture[i], this.picture[i]);
                }
                this.createCoefficients(txSize, 1000L);
                this.check(txSize, txType, false);
            }
        });
    }

}
