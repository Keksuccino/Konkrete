package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.Av1Tables;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compares every kernel with {@link IntraReference} for all bit depths and block sizes. Real videos nearly never have the pixels that get close to the limits of the lanes, so a wrong bias would stay unnoticed
 * there. That's why many blocks here only have the lowest and the highest pixels.
 */
class IntraKernelsTest {

    /** Distance between two rows of the picture in bytes, and the position of the first byte of the block in it. */
    private static final int STRIDE = 320;
    private static final int START = (3 * STRIDE) + 24;
    /** All sizes together have 19 blocks of up to 64x64 pixels. The smaller ones get tested more often, because each of them has fewer pixels that could go wrong. */
    private static final int PIXELS_PER_SIZE = 5000;

    private final Random random = new Random(1);
    private int bitDepth;
    private int bytes;
    private IntraKernels kernels;
    /** Contains the block, the column on its left, and the row above it. */
    private final byte[] picture = new byte[STRIDE * 140];
    /** What the picture has to look like. */
    private final byte[] expectedPicture = new byte[STRIDE * 140];
    private int width;
    private int height;

    private void setBitDepth(int bitDepth) {
        this.bitDepth = bitDepth;
        this.bytes = (bitDepth == 8) ? 1 : 2;
        this.kernels = (bitDepth == 8) ? new ByteIntraKernels() : new ShortIntraKernels(bitDepth);
        for (int i = 0; i < this.picture.length; i += this.bytes) this.set(this.picture, i, this.randomPixel(0));
        System.arraycopy(this.picture, 0, this.expectedPicture, 0, this.picture.length);
    }

    private interface BlockTest {

        void run();

    }

    /** Runs a test several times for all block sizes, with other pixels every time. */
    private void forAllSizes(int maxSize, int pixelsPerSize, BlockTest test) {
        for (int txSize = 0; txSize < Av1Tables.TX_WIDTH.length; txSize++) {
            this.width = Av1Tables.TX_WIDTH[txSize];
            this.height = Av1Tables.TX_HEIGHT[txSize];
            if (Math.max(this.width, this.height) > maxSize) continue;
            for (int pixels = 0; pixels < pixelsPerSize; pixels += this.width * this.height) {
                this.fillEdges();
                test.run();
            }
        }
    }

    // Pixels

    private int maximum() {
        return (1 << this.bitDepth) - 1;
    }

    /** Fills the row above the block, the column on its left and the corner with other pixels. */
    private void fillEdges() {
        int kind = this.random.nextInt(5);
        for (int i = -1; i < (this.width + this.height); i++) this.setEverywhere(START - STRIDE + (i * this.bytes), this.randomPixel(kind));
        for (int i = 0; i < (this.width + this.height); i++) this.setEverywhere(START - this.bytes + (i * STRIDE), this.randomPixel(kind));
    }

    private void setEverywhere(int offset, int value) {
        this.set(this.picture, offset, value);
        this.set(this.expectedPicture, offset, value);
    }

    private int randomPixel(int kind) {
        return switch (kind) {
            case 0 -> this.random.nextInt(this.maximum() + 1);
            case 1 -> this.random.nextBoolean() ? this.maximum() : 0;
            case 2 -> this.maximum() - this.random.nextInt(3);
            case 3 -> this.random.nextInt(3);
            default -> (this.maximum() / 2) + this.random.nextInt(40) - 20;
        };
    }

    private void set(byte[] pixels, int offset, int value) {
        pixels[offset] = (byte) value;
        if (this.bytes == 2) pixels[offset + 1] = (byte) (value >> 8);
    }

    private int get(byte[] pixels, int offset) {
        return (this.bytes == 1) ? (pixels[offset] & 255) : ((pixels[offset] & 255) | ((pixels[offset + 1] & 255) << 8));
    }

    /** Creates the edges of the specification from the picture. They can be longer than the block. */
    private IntraReference reference(int aboveCount, int leftCount, boolean haveAbove, boolean haveLeft) {
        IntraReference reference = new IntraReference(this.bitDepth, this.width, this.height);
        int middle = 1 << (this.bitDepth - 1);
        int firstAbove = this.get(this.picture, START - STRIDE);
        int firstLeft = this.get(this.picture, START - this.bytes);
        for (int i = 0; i < (this.width + this.height); i++) {
            reference.above[IntraReference.ORIGIN + i] = haveAbove ? this.get(this.picture, START - STRIDE + (Math.min(i, aboveCount - 1) * this.bytes)) : haveLeft ? firstLeft : (middle - 1);
            reference.left[IntraReference.ORIGIN + i] = haveLeft ? this.get(this.picture, START - this.bytes + (Math.min(i, leftCount - 1) * STRIDE)) : haveAbove ? firstAbove : (middle + 1);
        }
        int corner = haveAbove ? (haveLeft ? this.get(this.picture, START - STRIDE - this.bytes) : firstAbove) : haveLeft ? firstLeft : middle;
        reference.above[IntraReference.ORIGIN - 1] = corner;
        reference.left[IntraReference.ORIGIN - 1] = corner;
        return reference;
    }

    private IntraReference reference() {
        return this.reference(this.width, this.height, true, true);
    }

    /** Checks the whole picture, so also that nothing outside of the block changed. */
    private void check(int[] expected, String what) {
        for (int y = 0; y < this.height; y++) {
            for (int x = 0; x < this.width; x++) this.set(this.expectedPicture, START + (y * STRIDE) + (x * this.bytes), expected[(y * this.width) + x]);
        }
        int wrong = Arrays.mismatch(this.expectedPicture, this.picture);
        if (wrong < 0) return;
        int position = ((wrong - START) & -this.bytes) + 24;
        assertEquals(this.get(this.expectedPicture, START + position - 24), this.get(this.picture, START + position - 24), what + ", " + this.width + "x" + this.height + ", x " + ((Math.floorMod(position, STRIDE) - 24) / this.bytes) + ", y " + Math.floorDiv(position, STRIDE));
    }

    // Kernels

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void simpleModes(int bitDepth) {
        this.setBitDepth(bitDepth);
        int left = START - this.bytes;
        this.forAllSizes(64, PIXELS_PER_SIZE, () -> {
            IntraReference reference = this.reference();
            this.kernels.vertical(this.picture, START, STRIDE, this.width, this.height, this.picture, START - STRIDE);
            this.check(reference.vertical(), "vertical");
            this.kernels.horizontal(this.picture, START, STRIDE, this.width, this.height, this.picture, left, STRIDE);
            this.check(reference.horizontal(), "horizontal");
            this.kernels.paeth(this.picture, START, STRIDE, this.width, this.height, this.picture, START - STRIDE, this.picture, left, STRIDE);
            this.check(reference.paeth(), "Paeth");
            this.kernels.smooth(this.picture, START, STRIDE, this.width, this.height, this.picture, START - STRIDE, this.picture, left, STRIDE);
            this.check(reference.smooth(), "smooth");
            this.kernels.smoothVertical(this.picture, START, STRIDE, this.width, this.height, this.picture, START - STRIDE, this.picture, left, STRIDE);
            this.check(reference.smoothVertical(), "smooth vertical");
            this.kernels.smoothHorizontal(this.picture, START, STRIDE, this.width, this.height, this.picture, START - STRIDE, this.picture, left, STRIDE);
            this.check(reference.smoothHorizontal(), "smooth horizontal");
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void averageOfAllEdgesThatExist(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.forAllSizes(64, PIXELS_PER_SIZE, () -> {
            for (int edges = 0; edges < 4; edges++) {
                boolean haveAbove = (edges & 1) != 0;
                boolean haveLeft = (edges & 2) != 0;
                // Edges that don't exist must not be read
                this.kernels.dc(this.picture, START, STRIDE, this.width, this.height, haveAbove ? this.picture : null, START - STRIDE, haveLeft ? this.picture : null, START - this.bytes, STRIDE, haveAbove, haveLeft);
                this.check(this.reference(this.width, this.height, haveAbove, haveLeft).dc(haveAbove, haveLeft), "DC");
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void recursiveMode(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.forAllSizes(32, PIXELS_PER_SIZE, () -> {
            for (int mode = 0; mode < 5; mode++) {
                this.kernels.recursive(this.picture, START, STRIDE, this.width, this.height, mode, this.picture, START - STRIDE, this.picture, START - this.bytes, STRIDE);
                this.check(this.reference().recursive(mode), "recursive mode " + mode);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void missingEdgesGetCompleted(int bitDepth) {
        this.setBitDepth(bitDepth);
        byte[] above = new byte[IntraKernels.EDGE_START + (64 * this.bytes) + 8];
        byte[] left = new byte[above.length];
        this.forAllSizes(64, 1, () -> {
            for (int edges = 0; edges < 4; edges++) {
                boolean haveAbove = (edges & 1) != 0;
                boolean haveLeft = (edges & 2) != 0;
                int availableWidth = 4 * (1 + this.random.nextInt(20));
                int availableHeight = 4 * (1 + this.random.nextInt(20));
                this.kernels.completeEdges(haveAbove ? this.picture : null, START - STRIDE, haveLeft ? this.picture : null, START - this.bytes, STRIDE, this.width, this.height, haveAbove, haveLeft, availableWidth, availableHeight, above, left);
                IntraReference expected = this.reference(availableWidth, availableHeight, haveAbove, haveLeft);
                int[] actualAbove = new int[this.width + 1];
                int[] actualLeft = new int[this.height];
                for (int i = 0; i <= this.width; i++) actualAbove[i] = this.get(above, IntraKernels.EDGE_START + ((i - 1) * this.bytes));
                for (int i = 0; i < this.height; i++) actualLeft[i] = this.get(left, IntraKernels.EDGE_START + (i * this.bytes));
                assertArrayEquals(Arrays.copyOfRange(expected.above, IntraReference.ORIGIN - 1, IntraReference.ORIGIN + this.width), actualAbove);
                assertArrayEquals(Arrays.copyOfRange(expected.left, IntraReference.ORIGIN, IntraReference.ORIGIN + this.height), actualLeft);
            }
        });
    }

    /** All angles, with every combination of edges, filters and lengths. */
    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void directionalModes(int bitDepth) {
        this.setBitDepth(bitDepth);
        for (int angle = 36; angle <= 212; angle++) {
            // The other angles don't exist
            int derivative = (angle < 90) ? angle : (angle < 180) ? (180 - angle) : (270 - angle);
            if ((angle == 90) || (angle == 180) || (DirectionalIntraPredictor.DERIVATIVES[derivative] == 0)) continue;
            int pAngle = angle;
            this.forAllSizes(64, 500, () -> this.checkDirectional(pAngle));
        }
    }

    private void checkDirectional(int angle) {
        boolean haveAbove = this.random.nextInt(8) != 0;
        boolean haveLeft = this.random.nextInt(8) != 0;
        boolean filterEdges = this.random.nextInt(4) != 0;
        boolean smooth = this.random.nextBoolean();
        // The pixels at the top right and at the bottom left don't always exist, and the frame can end anywhere
        int shorterSide = Math.min(this.width, this.height);
        int pixelsLeft = this.random.nextBoolean() ? 256 : (4 * (1 + this.random.nextInt((this.width + this.height) >> 2)));
        int pixelsBelow = this.random.nextBoolean() ? 256 : (4 * (1 + this.random.nextInt((this.width + this.height) >> 2)));
        int aboveCount = Math.min(this.width + (((angle < 90) && this.random.nextBoolean()) ? shorterSide : 0), pixelsLeft);
        int leftCount = Math.min(this.height + (((angle > 180) && this.random.nextBoolean()) ? shorterSide : 0), pixelsBelow);
        int[] expected = this.reference(aboveCount, leftCount, haveAbove, haveLeft).directional(angle, haveAbove, haveLeft, pixelsLeft, pixelsBelow, filterEdges, smooth);
        this.kernels.directional(this.picture, START, STRIDE, this.width, this.height, angle, this.picture, START - STRIDE, aboveCount, leftCount, haveAbove, haveLeft, filterEdges, smooth);
        this.check(expected, "angle " + angle);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void chromaFromLumaWithAllFormats(int bitDepth) {
        this.setBitDepth(bitDepth);
        byte[] luma = new byte[(64 * 128) + 8];
        for (int format = 0; format < 3; format++) {
            int shiftX = (format == 0) ? 0 : 1;
            int shiftY = (format == 2) ? 1 : 0;
            this.forAllSizes(32, PIXELS_PER_SIZE, () -> {
                int kind = this.random.nextInt(5);
                int outliers = this.random.nextInt(5);
                for (int i = 0; i < (luma.length - 1); i += this.bytes) this.set(luma, i, this.randomPixel((this.random.nextInt(8) == 0) ? outliers : kind));
                int availableWidth = 4 * (1 + this.random.nextInt(10));
                int availableHeight = 4 * (1 + this.random.nextInt(10));
                this.kernels.loadLuma(luma, 0, 128, shiftX, shiftY, this.width, this.height, availableWidth, availableHeight);
                // Both chroma planes use the same luma pixels
                for (int plane = 1; plane < 3; plane++) {
                    int alpha = this.random.nextInt(33) - 16;
                    IntraReference reference = this.reference();
                    int dc = reference.dc(true, true)[0];
                    int[] expected = reference.chromaFromLuma((x, y) -> this.get(luma, (y * 128) + (x * this.bytes)), shiftX, shiftY, availableWidth << shiftX, availableHeight << shiftY, alpha, dc);
                    this.kernels.chromaFromLuma(this.picture, START, STRIDE, this.width, this.height, alpha, this.picture, START - STRIDE, this.picture, START - this.bytes, STRIDE, true, true);
                    this.check(expected, "alpha " + alpha);
                }
            });
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void palettes(int bitDepth) {
        this.setBitDepth(bitDepth);
        this.forAllSizes(64, PIXELS_PER_SIZE, () -> {
            // A color is at the same position as a pixel would be, and the color map starts after them
            byte[] colors = new byte[8 * this.bytes];
            for (int i = 0; i < 8; i++) this.set(colors, i * this.bytes, this.randomPixel(this.random.nextInt(5)));
            int first = 3;
            int map = first + (2 * this.bytes);
            int mapStride = ((this.width + 7) >> 3) + this.random.nextInt(3);
            int[] commands = new int[map + (mapStride * this.height)];
            for (int i = 0; i < colors.length; i++) commands[first + (i >> 2)] |= (colors[i] & 255) << ((i & 3) << 3);
            for (int i = map; i < commands.length; i++) commands[i] = this.random.nextInt() & 0x77777777;
            boolean secondHalf = (this.width == 4) && this.random.nextBoolean();
            int start = secondHalf ? 4 : 0;
            int[] expected = new int[this.width * this.height];
            for (int i = 0; i < expected.length; i++) {
                int x = start + (i % this.width);
                int index = (commands[map + ((i / this.width) * mapStride) + (x >> 3)] >> ((x & 7) << 2)) & 7;
                expected[i] = this.get(colors, index * this.bytes);
            }
            this.kernels.palette(this.picture, START, STRIDE, this.width, this.height, commands, first, map, mapStride, secondHalf);
            this.check(expected, "palette");
        });
    }

}
