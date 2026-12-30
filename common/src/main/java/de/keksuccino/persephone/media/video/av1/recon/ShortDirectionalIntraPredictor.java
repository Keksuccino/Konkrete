package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortBasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The directional intra prediction for pixels with 10 and 12 bits, which have two bytes. It calculates four pixels at once, in the lanes of {@link ShortLanes}. Positions on the edges count bytes here.
 */
final class ShortDirectionalIntraPredictor extends DirectionalIntraPredictor {

    private static final int START = ShortIntraEdge.START;

    /** If the pixels have 12 bits. */
    private final boolean deep;

    ShortDirectionalIntraPredictor(int bitDepth) {
        super(new ShortIntraEdge(bitDepth), new ShortIntraEdge(bitDepth), bitDepth);
        this.deep = bitDepth > 10;
    }

    @Override
    int getPixel(byte[] pixels, int offset) {
        return ShortLanes.getPixel(pixels, offset);
    }

    @Override
    void fill(byte[] target, int offset, int stride, int width, int height, int value) {
        ShortBasicIntraPredictor.fill(target, offset, stride, width, height, value);
    }

    // The small methods below have at most 35 bytes of bytecode. HotSpot only inlines such methods everywhere, for larger ones it depends on profiles that are different in every run.

    /**
     * Mixes four pairs of neighboring pixels.
     *
     * @param position Index of the first byte in the edge.
     * @param weight How much the second pixel of a pair counts, 0 to 31. The other one has 32 - weight.
     */
    private long mix(byte[] edge, int position, long weight) {
        return this.mix(ShortLanes.getRow(edge, position), ShortLanes.getRow(edge, position + 2), weight);
    }

    /** The same for an upsampled edge, where the pairs start at every second pixel. */
    private long mixUpsampled(byte[] edge, int position, long weight) {
        long first = ShortLanes.getRow(edge, position);
        long second = ShortLanes.getRow(edge, position + 8);
        return this.mix(ShortLanes.evenLanes(first, second), ShortLanes.evenLanes(first >>> 16, second >>> 16), weight);
    }

    /** {@code (a * (32 - weight) + b * weight + 16) / 32} in every lane. */
    private long mix(long a, long b, long weight) {
        if (this.deep) return mixDeep(a, b, weight);
        return ((sum(a, b, weight) + (16 * ShortLanes.LANES)) >>> 5) & (0x03FF * ShortLanes.LANES);
    }

    /** At most 32752 with the rounding for pixels with 10 bits. */
    private static long sum(long a, long b, long weight) {
        return (a << 5) + ((b - a) * weight);
    }

    /**
     * The sums of 12-bit pixels don't fit into a lane, so the lowest 2 bits of the pixels get their own sums. What's left of them after a shift by 2 goes to the sums of the other bits. The result is the
     * same, because these are multiples of 4 before the shift. The highest sum is 32764.
     */
    private static long mixDeep(long a, long b, long weight) {
        long high = sum((a >>> 2) & (0x03FF * ShortLanes.LANES), (b >>> 2) & (0x03FF * ShortLanes.LANES), weight);
        long low = sum(a & (3 * ShortLanes.LANES), b & (3 * ShortLanes.LANES), weight) + (16 * ShortLanes.LANES);
        return ((high + ((low >>> 2) & (0x3FFF * ShortLanes.LANES))) >>> 3) & (0x0FFF * ShortLanes.LANES);
    }

    @Override
    void joinEdges(byte[] aboveEdge, byte[] leftEdge, int height) {
        for (int i = 0; i < (height << 1); i += 8) {
            long pixels = ShortLanes.getRow(leftEdge, START + i);
            long swapped = ((pixels & ShortLanes.EVEN_LANES) << 16) | ((pixels >>> 16) & ShortLanes.EVEN_LANES);
            ShortLanes.setRow(aboveEdge, START - 10 - i, Long.rotateRight(swapped, 32));
        }
    }

    @Override
    void copyRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int position, int step) {
        int source = START + (position << 1);
        for (int y = 0; y < height; y++, offset += stride, source += step << 1) {
            for (int x = 0; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, ShortLanes.getRow(edge, source + x));
            }
        }
    }

    @Override
    void predictRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        int length = width + height;
        int last = START + ((length - 1) << 1);
        // Only steep angles can go over the end of the edge
        if (step > 64) ShortIntraEdge.repeat(edge, length, length + width - 1, ShortLanes.getPixel(edge, last));
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + ((position >> 6) << 1);
            if (base >= last) {
                ShortBasicIntraPredictor.fill(target, offset, stride, width, height - y, ShortLanes.getPixel(edge, last));
                return;
            }
            long weight = (position >> 1) & 31;
            for (int x = 0; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, this.mix(edge, base + x, weight));
            }
        }
    }

    @Override
    void predictRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + ((position >> 5) << 1);
            long weight = position & 31;
            for (int x = 0; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, this.mixUpsampled(edge, base + (x << 1), weight));
            }
        }
    }

    @Override
    void predictRemainingRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int first = countLeftPixels(y, step);
            if (first >= width) return;
            // The first pixels of the first group come from the left edge and have to stay like they are
            long mask = -1L << ((first & 3) << 4);
            int x = (first & ~3) << 1;
            int base = START + ((position >> 6) << 1);
            long weight = (position >> 1) & 31;
            ShortLanes.setRow(target, offset + x, (ShortLanes.getRow(target, offset + x) & ~mask) | (this.mix(edge, base + x, weight) & mask));
            for (x += 8; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, this.mix(edge, base + x, weight));
            }
        }
    }

    @Override
    void predictRemainingRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int first = countLeftPixels(y, step);
            if (first >= width) return;
            long mask = -1L << ((first & 3) << 4);
            int x = (first & ~3) << 1;
            int base = START + ((position >> 5) << 1);
            long weight = position & 31;
            ShortLanes.setRow(target, offset + x, (ShortLanes.getRow(target, offset + x) & ~mask) | (this.mixUpsampled(edge, base + (x << 1), weight) & mask));
            for (x += 8; x < (width << 1); x += 8) {
                ShortLanes.setRow(target, offset + x, this.mixUpsampled(edge, base + (x << 1), weight));
            }
        }
    }

    @Override
    void predictColumns(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        // Columns with pixels from the left edge start at most 4 pixels in front of it. The limit is for the other ones of the same group, their pixels don't matter.
        int limit = START - 8;
        for (int y = 0; y < height; y += 4, offset += stride << 2) {
            int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(y + 3, aboveStep));
            int start = START + (y << 1);
            for (int x = 0, position = step; x < columns; x += 4) {
                long column0 = this.mix(edge, Math.max(start + ((position >> 6) << 1), limit), (position >> 1) & 31);
                position += step;
                long column1 = this.mix(edge, Math.max(start + ((position >> 6) << 1), limit), (position >> 1) & 31);
                position += step;
                long column2 = this.mix(edge, Math.max(start + ((position >> 6) << 1), limit), (position >> 1) & 31);
                position += step;
                long column3 = this.mix(edge, Math.max(start + ((position >> 6) << 1), limit), (position >> 1) & 31);
                position += step;
                ShortLanes.setColumns(target, offset + (x << 1), stride, column0, column1, column2, column3);
            }
        }
    }

    @Override
    void predictColumnsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        int limit = START - 16;
        for (int y = 0; y < height; y += 4, offset += stride << 2) {
            int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(y + 3, aboveStep));
            int start = START + (y << 2);
            for (int x = 0, position = step; x < columns; x += 4) {
                long column0 = this.mixUpsampled(edge, Math.max(start + ((position >> 5) << 1), limit), position & 31);
                position += step;
                long column1 = this.mixUpsampled(edge, Math.max(start + ((position >> 5) << 1), limit), position & 31);
                position += step;
                long column2 = this.mixUpsampled(edge, Math.max(start + ((position >> 5) << 1), limit), position & 31);
                position += step;
                long column3 = this.mixUpsampled(edge, Math.max(start + ((position >> 5) << 1), limit), position & 31);
                position += step;
                ShortLanes.setColumns(target, offset + (x << 1), stride, column0, column1, column2, column3);
            }
        }
    }

}
