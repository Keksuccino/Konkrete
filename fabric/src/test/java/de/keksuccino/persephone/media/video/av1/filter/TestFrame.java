package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.IntBinaryOperator;
import java.util.function.IntConsumer;

import static org.junit.jupiter.api.Assertions.fail;

/**
 * A small frame for tests of the loop filters, with any format and any pixels. It has everything that the filters need from a {@link DecodingFrame}, without a video.<br><br>
 *
 * After the constructor, a test sets the filters in the {@link #header}, calls {@link #prepare()}, sets the parameters of the blocks and units, and fills the planes. {@link #saveBoundaries()} has to come before
 * the first filter. Pixels are arrays with {@code [y][x]} as index.
 */
final class TestFrame {

    final PixelFormat format;
    final FrameHeader header;
    final DecodingFrame frame = new DecodingFrame();
    /** The size of the frame in the memory without padding, in luma pixels. That's a multiple of 8. */
    private final int codedWidth;
    private final int codedHeight;
    private byte[][] unfiltered;

    TestFrame(@NotNull PixelFormat format, int width, int height) {
        this.format = format;
        SequenceHeader sequence = new SequenceHeader();
        sequence.enableCdef = true;
        sequence.bitDepth = format.bitDepth();
        sequence.numPlanes = format.numPlanes();
        sequence.subsamplingX = format.chromaShiftX();
        sequence.subsamplingY = format.chromaShiftY();
        this.header = new FrameHeader(sequence);
        this.header.frameWidth = width;
        this.header.upscaledWidth = width;
        this.header.frameHeight = height;
        this.header.miCols = 2 * ((width + 7) >> 3);
        this.header.miRows = 2 * ((height + 7) >> 3);
        this.codedWidth = this.header.miCols * 4;
        this.codedHeight = this.header.miRows * 4;
        this.frame.header = this.header;
        this.frame.sequence = sequence;
        this.frame.superblockSize4 = 16;
        this.frame.rows64 = (this.header.miRows + 15) >> 4;
        this.frame.superblockRows = this.frame.rows64;
        this.frame.stripes = (height + 8 + 63) >> 6;
        this.frame.picture = new FramePool<>(Av1Frame::new, 16).acquire(this.codedWidth, this.codedHeight, format);
        this.frame.picture.header = this.header;
    }

    /** Prepares the frame for the filters that the header uses. */
    void prepare() {
        this.frame.cdef.prepare(this.frame);
        this.frame.restoration.prepare(this.frame);
        this.frame.boundaries.prepare(this.frame);
    }

    /** The width of a plane in the memory without padding. The pixels behind {@link PixelFormat#planeWidth} aren't visible, but CDEF filters them too. */
    int codedWidth(int plane) {
        return this.codedWidth >> this.format.shiftX(plane);
    }

    int codedHeight(int plane) {
        return this.codedHeight >> this.format.shiftY(plane);
    }

    /** Sets all pixels of a plane, including the ones that aren't visible. The function gets x and y. Its results get limited to the range of a pixel. */
    void fill(int plane, @NotNull IntBinaryOperator pixels) {
        byte[] target = this.frame.picture.planes[plane];
        for (int y = 0; y < this.codedHeight(plane); y++) {
            for (int x = 0; x < this.codedWidth(plane); x++) {
                int pixel = Math.max(0, Math.min(this.format.maxValue(), pixels.applyAsInt(x, y)));
                int position = this.position(plane, x, y);
                target[position] = (byte) pixel;
                if (this.format.pixelShift() != 0) target[position + 1] = (byte) (pixel >> 8);
            }
        }
    }

    /**
     * Fills all planes with one of many different patterns: noise, only the lowest and highest pixels, thin and thick lines in all directions, ramps, single dots, and areas with different patterns.
     */
    void fill(@NotNull Random random) {
        for (int plane = 0; plane < this.format.numPlanes(); plane++) {
            int max = this.format.maxValue();
            int amplitude = 1 << random.nextInt(this.format.bitDepth() + 1);
            int base = random.nextInt(max + 1);
            int slopeX = random.nextInt(9) - 4;
            int slopeY = random.nextInt(9) - 4;
            int areaShiftX = 3 + random.nextInt(4);
            int areaShiftY = 3 + random.nextInt(4);
            int[] bases = random.ints(64, 0, max + 1).toArray();
            int[] amplitudes = random.ints(64, 0, this.format.bitDepth() + 1).map(bits -> 1 << bits).toArray();
            this.fill(plane, switch (random.nextInt(8)) {
                case 0 -> (x, y) -> random.nextInt(max + 1);
                case 1 -> (x, y) -> random.nextBoolean() ? 0 : max;
                case 2 -> (x, y) -> (((x * slopeX) + (y * slopeY)) & 2) == 0 ? 0 : max;
                case 3 -> (x, y) -> base + (((x * slopeX) + (y * slopeY)) >> 1) + random.nextInt(amplitude);
                case 4 -> (x, y) -> (((x * slopeX) + (y * slopeY)) & 15) < 8 ? base : (base + amplitude);
                case 5 -> (x, y) -> (random.nextInt(12) != 0) ? base : random.nextBoolean() ? (base + amplitude) : (base - amplitude);
                case 6 -> (x, y) -> base + random.nextInt((2 * amplitude) + 1) - amplitude;
                default -> (x, y) -> {
                    int area = ((x >> areaShiftX) + ((y >> areaShiftY) * 5)) & 63;
                    return bases[area] + random.nextInt((2 * amplitudes[area]) + 1) - amplitudes[area];
                };
            });
        }
    }

    int @NotNull [][] read(int plane) {
        int[][] pixels = new int[this.codedHeight(plane)][this.codedWidth(plane)];
        for (int y = 0; y < pixels.length; y++) {
            for (int x = 0; x < pixels[y].length; x++) {
                pixels[y][x] = this.get(this.frame.picture.planes, plane, x, y);
            }
        }
        return pixels;
    }

    private int position(int plane, int x, int y) {
        return Av1Frame.ORIGIN + (y * this.frame.picture.strides[plane]) + (x << this.format.pixelShift());
    }

    private int get(byte[][] planes, int plane, int x, int y) {
        byte[] source = planes[plane];
        int position = this.position(plane, x, y);
        int pixel = source[position] & 255;
        return (this.format.pixelShift() == 0) ? pixel : (pixel | ((source[position + 1] & 255) << 8));
    }

    /** Saves the unfiltered rows around the stripes. */
    void saveBoundaries() {
        SuperResolution superResolution = new SuperResolution(this.format.bitDepth());
        for (int stripe = 0; stripe < this.frame.stripes; stripe++) {
            this.frame.boundaries.save(this.frame, stripe, superResolution);
        }
    }

    /**
     * Runs a filter for all stripes in a random order, because several threads do that too.
     */
    void filterStripes(@NotNull Random random, @NotNull IntConsumer filter) {
        this.unfiltered = new byte[this.format.numPlanes()][];
        for (int plane = 0; plane < this.format.numPlanes(); plane++) this.unfiltered[plane] = this.frame.picture.planes[plane].clone();
        List<Integer> stripes = new ArrayList<>();
        for (int stripe = 0; stripe < this.frame.stripes; stripe++) stripes.add(stripe);
        Collections.shuffle(stripes, random);
        for (int stripe : stripes) filter.accept(stripe);
    }

    /**
     * Compares a plane after {@link #filterStripes}.
     *
     * @param width The size of the area that gets compared. Nothing below and on the left side of it may have changed.
     * @param freePixels Number of pixels on the right side of the area that may have any value.
     * @param name Tells which test failed.
     * @return The number of pixels that the filter changed.
     */
    int check(int plane, int @NotNull [][] expected, int width, int height, int freePixels, @NotNull String name) {
        int changed = 0;
        byte[] before = this.unfiltered[plane];
        byte[] after = this.frame.picture.planes[plane];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = this.get(this.frame.picture.planes, plane, x, y);
                if (pixel != expected[y][x]) fail(name + ", plane " + plane + ", x " + x + ", y " + y + ": " + pixel + " instead of " + expected[y][x]);
                if (pixel != this.get(this.unfiltered, plane, x, y)) changed++;
            }
        }
        int stride = this.frame.picture.strides[plane];
        for (int i = 0; i < after.length; i++) {
            if (before[i] == after[i]) continue;
            int y = Math.floorDiv(i - Av1Frame.ORIGIN, stride);
            int x = Math.floorMod(i - Av1Frame.ORIGIN, stride) >> this.format.pixelShift();
            if ((y < 0) || (y >= height) || (x >= (width + freePixels))) fail(name + ", plane " + plane + ": wrote to x " + x + ", y " + y);
        }
        return changed;
    }

}
