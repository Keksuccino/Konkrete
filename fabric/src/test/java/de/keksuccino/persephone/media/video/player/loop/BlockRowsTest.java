package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every row of blocks that got written has to give exactly the same pixels again, no matter how extreme they are.
 */
class BlockRowsTest {

    private static final int START = 48;

    @ParameterizedTest
    @ValueSource(ints = {8, 10, 12})
    void restoresExtremePixels(int bitDepth) {
        Random random = new Random(bitDepth);
        PixelFormat format = new PixelFormat(bitDepth, 1, 1, 1);
        BlockRows writer = BlockRows.create(format);
        BlockRows reader = BlockRows.create(format);
        for (int i = 0; i < 3000; i++) {
            Plane before = new Plane(format, 1 + random.nextInt(150));
            Plane after = new Plane(format, before.width);
            // Differences of every size, around every brightness, and with lanes that would overflow into their neighbors
            before.fillRandomly(random);
            after.fillLike(before, random);
            boolean known = random.nextInt(4) != 0;
            check(writer, reader, known ? before : null, after, random.nextInt(3) == 0, 1 + random.nextInt(8), random.nextInt(9));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 12})
    void restoresEveryDifference(int bitDepth) {
        PixelFormat format = new PixelFormat(bitDepth, 1, 1, 1);
        BlockRows rows = BlockRows.create(format);
        int max = format.maxValue();
        for (int difference = -max; difference <= max; difference++) {
            Plane before = new Plane(format, 16);
            Plane after = new Plane(format, 16);
            for (int y = -1; y < 8; y++) {
                for (int x = 0; x < 16; x++) {
                    // Every second pixel changes in the first block, all of them in the second one
                    int old = (difference < 0) ? max : 0;
                    before.set(x, y, old);
                    after.set(x, y, ((x > 7) || (((x + y) & 1) == 0)) ? (old + difference) : old);
                }
            }
            check(rows, rows, before, after, false, 8, 0);
        }
    }

    @Test
    void unchangedPixelsNeedNoSpace() {
        PixelFormat format = PixelFormat.YUV_420_8;
        BlockRows rows = BlockRows.create(format);
        Plane plane = new Plane(format, 1000);
        plane.fillRandomly(new Random(1L));
        byte[] data = new byte[rows.getMaxBytes(plane.width)];
        assertEquals(16, rows.write(plane.pixels, plane.index(0, 0), plane.stride, plane.pixels.clone(), plane.index(0, 0), plane.stride, plane.width, 8, false, data, 0));
    }

    /**
     * Fading videos change everywhere, but every pixel by the same amount. Then a block only needs its header and that amount.
     */
    @ParameterizedTest
    @CsvSource({"8, 7, 2", "8, -90, 2", "10, 300, 3", "12, -2000, 3"})
    void storesTheSmallestKindOfDifferences(int bitDepth, int difference, int blockBytes) {
        PixelFormat format = new PixelFormat(bitDepth, 1, 1, 1);
        BlockRows rows = BlockRows.create(format);
        Plane before = new Plane(format, 400);
        Plane after = new Plane(format, 400);
        Random random = new Random(3L);
        for (int y = -1; y < 8; y++) {
            for (int x = 0; x < 400; x++) {
                int old = Math.max(0, -difference) + random.nextInt(format.maxValue() + 1 - Math.abs(difference));
                before.set(x, y, old);
                after.set(x, y, old + difference);
            }
        }
        byte[] data = new byte[rows.getMaxBytes(400)];
        assertEquals(8 + (50 * blockBytes), rows.write(before.pixels, before.index(0, 0), before.stride, after.pixels, after.index(0, 0), after.stride, 400, 8, false, data, 0));
        // Blocks with a single color only need their header
        for (int i = 0; i < after.pixels.length; i++) after.pixels[i] = 1;
        assertEquals(8 + 50, rows.write(null, 0, 0, after.pixels, after.index(0, 0), after.stride, 400, 8, false, data, 0));
    }

    @Test
    void ignoresPixelsNextToThePicture() {
        PixelFormat format = PixelFormat.YUV_420_8;
        BlockRows rows = BlockRows.create(format);
        Plane before = new Plane(format, 13);
        before.fillRandomly(new Random(2L));
        Plane after = new Plane(format, 13);
        System.arraycopy(before.pixels, 0, after.pixels, 0, before.pixels.length);
        for (int y = -1; y < 8; y++) after.set(13, y, after.get(13, y) ^ 1);
        byte[] data = new byte[rows.getMaxBytes(13)];
        assertEquals(8, rows.write(before.pixels, before.index(0, 0), before.stride, after.pixels, after.index(0, 0), after.stride, 13, 8, false, data, 0));
    }

    private static void check(BlockRows writer, BlockRows reader, Plane before, Plane after, boolean first, int rows, int position) {
        byte[] data = new byte[position + writer.getMaxBytes(after.width)];
        byte[] expectedPixels = after.pixels.clone();
        int end = writer.write((before != null) ? before.pixels : null, START + after.stride, after.stride, after.pixels, START + after.stride, after.stride, after.width, rows, first, data, position);
        assertTrue((end + BlockRows.SLACK) <= data.length);
        assertArrayEquals(expectedPixels, after.pixels);
        // The bytes behind the data belong to the next row of blocks
        Arrays.fill(data, end, data.length, (byte) 0x5A);
        Plane result = new Plane(after.format, after.width);
        if (before != null) {
            System.arraycopy(before.pixels, 0, result.pixels, 0, before.pixels.length);
            result.repeatEdges();
        } else {
            Arrays.fill(result.pixels, (byte) 0x33);
        }
        for (int x = 0; x < result.alignedWidth; x++) result.set(x, -1, after.get(Math.min(x, after.width - 1), -1));
        byte[] old = result.pixels.clone();
        assertEquals(end, reader.read(data, position, result.pixels, START + result.stride, result.stride, result.width, rows, first));
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < after.width; x++) {
                if (after.get(x, y) != result.get(x, y)) fail("Pixel " + x + ", " + y + " is " + result.get(x, y) + " instead of " + after.get(x, y));
            }
        }
        // Nothing outside of the blocks may change
        for (int y = 0; y < rows; y++) System.arraycopy(old, result.index(0, y), result.pixels, result.index(0, y), result.alignedWidth << result.format.pixelShift());
        assertArrayEquals(old, result.pixels);
    }

    /** 8 rows of pixels with one more above them. */
    private static final class Plane {

        private final PixelFormat format;
        private final int width;
        private final int alignedWidth;
        private final int stride;
        private final byte[] pixels;

        private Plane(PixelFormat format, int width) {
            this.format = format;
            this.width = width;
            this.alignedWidth = (width + 7) & ~7;
            this.stride = (this.alignedWidth << format.pixelShift()) + 24;
            this.pixels = new byte[START + (this.stride * 9) + 64];
        }

        private int index(int x, int y) {
            return START + ((y + 1) * this.stride) + (x << this.format.pixelShift());
        }

        private int get(int x, int y) {
            int index = this.index(x, y);
            return (this.format.pixelShift() == 0) ? (this.pixels[index] & 0xFF) : ((this.pixels[index] & 0xFF) | ((this.pixels[index + 1] & 0xFF) << 8));
        }

        private void set(int x, int y, int value) {
            int index = this.index(x, y);
            this.pixels[index] = (byte) value;
            if (this.format.pixelShift() != 0) this.pixels[index + 1] = (byte) (value >> 8);
        }

        private int limit(int value) {
            return Math.max(0, Math.min(value, this.format.maxValue()));
        }

        /** Every block gets its own range of values. Many of them touch the lowest or the highest possible one. */
        private void fillRandomly(Random random) {
            for (int block = 0; block < this.alignedWidth; block += 8) {
                int max = this.format.maxValue();
                int range = random.nextInt(1 + (max >> random.nextInt(this.format.bitDepth() + 1)));
                int base = switch (random.nextInt(4)) {
                    case 0 -> 0;
                    case 1 -> max;
                    default -> random.nextInt(max + 1);
                };
                for (int y = -1; y < 8; y++) {
                    for (int x = block; x < (block + 8); x++) this.set(x, y, this.limit(base + random.nextInt((2 * range) + 1) - range));
                }
            }
        }

        /** Copies a plane and changes nothing, some pixels, some rows or everything in every block. */
        private void fillLike(Plane other, Random random) {
            Plane different = new Plane(this.format, this.width);
            different.fillRandomly(random);
            for (int block = 0; block < this.alignedWidth; block += 8) {
                int kind = random.nextInt(5);
                int range = random.nextInt(1 + (this.format.maxValue() >> random.nextInt(this.format.bitDepth() + 1)));
                int offset = random.nextInt((2 * range) + 1) - range;
                for (int y = -1; y < 8; y++) {
                    boolean rowChanges = random.nextBoolean();
                    for (int x = block; x < (block + 8); x++) {
                        int value = other.get(x, y);
                        if (kind == 1) value = different.get(x, y);
                        if ((kind == 2) || ((kind == 3) && rowChanges)) value = this.limit(value + random.nextInt((2 * range) + 1) - range);
                        if (kind == 4) value = this.limit(value + offset);
                        this.set(x, y, value);
                    }
                }
            }
        }

        private void repeatEdges() {
            for (int y = -1; y < 8; y++) {
                for (int x = this.width; x < this.alignedWidth; x++) this.set(x, y, this.get(this.width - 1, y));
            }
        }

    }

}
