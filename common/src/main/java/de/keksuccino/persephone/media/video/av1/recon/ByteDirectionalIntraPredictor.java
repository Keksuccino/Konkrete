package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.BasicIntraPredictor;
import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

/**
 * The directional intra prediction for pixels with one byte. It calculates eight pixels at once.
 */
final class ByteDirectionalIntraPredictor extends DirectionalIntraPredictor {

    private static final int START = ByteIntraEdge.START;

    ByteDirectionalIntraPredictor() {
        super(new ByteIntraEdge(), new ByteIntraEdge(), 8);
    }

    @Override
    int getPixel(byte[] pixels, int offset) {
        return pixels[offset] & 255;
    }

    @Override
    void fill(byte[] target, int offset, int stride, int width, int height, int value) {
        BasicIntraPredictor.fill(target, offset, stride, width, height, value);
    }

    /**
     * Mixes eight pairs of neighboring pixels: {@code (edge[ i ] * (32 - weight) + edge[ i + 1 ] * weight + 16) / 32}. For fewer pixels, the lowest bytes of the result are the first
     * pixels.<br><br>
     *
     * This and the methods it uses are tiny on purpose. HotSpot only inlines methods up to 35 bytes of bytecode everywhere, for larger ones it depends on profiles that are different
     * in every run. Calling them for every column makes large blocks a lot slower.
     */
    private static long mix(byte[] edge, int position, long weight) {
        return mix(IntraLanes.getLong(edge, position), IntraLanes.getLong(edge, position + 1), weight);
    }

    /**
     * @param pixels The first pixels of the pairs.
     * @param nextPixels The second pixels of the pairs.
     */
    private static long mix(long pixels, long nextPixels, long weight) {
        return mixLanes(pixels & IntraLanes.EVEN, (pixels >>> 8) & IntraLanes.EVEN, (nextPixels >>> 8) & IntraLanes.EVEN, weight);
    }

    private static long mixLanes(long a, long b, long c, long weight) {
        return ((sum(a, b, weight) >>> 5) & IntraLanes.EVEN) | ((sum(b, c, weight) << 3) & IntraLanes.ODD);
    }

    /**
     * 32 times the result of mixing two pixels in every lane, and 16 for rounding.
     */
    private static long sum(long a, long b, long weight) {
        return (a << 5) + ((b - a) * weight) + (16L * IntraLanes.LANES);
    }

    /**
     * The same as {@link #mix(byte[], int, long)} for an upsampled edge, where the pairs start at every second pixel.
     */
    private static long mixUpsampled(byte[] edge, int position, long weight) {
        return (mixUpsampled(IntraLanes.getLong(edge, position), weight) & 0xFFFFFFFFL) | ((long) mixUpsampled(IntraLanes.getLong(edge, position + 8), weight) << 32);
    }

    private static int mixUpsampled(long pixels, long weight) {
        return IntraLanes.pack((sum(pixels & IntraLanes.EVEN, (pixels >>> 8) & IntraLanes.EVEN, weight) >>> 5) & IntraLanes.EVEN);
    }

    @Override
    void joinEdges(byte[] aboveEdge, byte[] leftEdge, int height) {
        for (int i = 0; i < height; i += 8) {
            IntraLanes.setLong(aboveEdge, START - 9 - i, Long.reverseBytes(IntraLanes.getLong(leftEdge, START + i)));
        }
    }

    @Override
    void copyRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int position, int step) {
        position += START;
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride, position += step) {
                IntraLanes.setInt(target, offset, IntraLanes.getInt(edge, position));
            }
            return;
        }
        for (int y = 0; y < height; y++, offset += stride, position += step) {
            for (int x = 0; x < width; x += 8) {
                IntraLanes.setLong(target, offset + x, IntraLanes.getLong(edge, position + x));
            }
        }
    }

    @Override
    void predictRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        int last = START + width + height - 1;
        // Only steep angles can go over the end of the edge
        if (step > 64) ByteIntraEdge.repeat(edge, last + 1, last + width, edge[last] & 255);
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + (position >> 6);
            if (base >= last) {
                BasicIntraPredictor.fill(target, offset, stride, width, height - y, edge[last] & 255);
                return;
            }
            long weight = (position >> 1) & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (int) mix(edge, base, weight));
            } else {
                for (int x = 0; x < width; x += 8) {
                    IntraLanes.setLong(target, offset + x, mix(edge, base + x, weight));
                }
            }
        }
    }

    @Override
    void predictRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = step; y < height; y++, position += step, offset += stride) {
            int base = START + (position >> 5);
            long weight = position & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, mixUpsampled(IntraLanes.getLong(edge, base), weight));
            } else {
                IntraLanes.setLong(target, offset, mixUpsampled(edge, base, weight));
            }
        }
    }

    @Override
    void predictRemainingRows(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int x = countLeftPixels(y, step);
            if (x >= width) return;
            // The first pixels of the first group come from the left edge and have to stay like they are
            long mask = -1L << ((x & 7) << 3);
            x &= ~7;
            int base = START + x + (position >> 6);
            long weight = (position >> 1) & 31;
            long pixels = mix(edge, base, weight) & mask;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (IntraLanes.getInt(target, offset) & (int) ~mask) | (int) pixels);
                continue;
            }
            IntraLanes.setLong(target, offset + x, (IntraLanes.getLong(target, offset + x) & ~mask) | pixels);
            for (x += 8, base += 8; x < width; x += 8, base += 8) {
                IntraLanes.setLong(target, offset + x, mix(edge, base, weight));
            }
        }
    }

    @Override
    void predictRemainingRowsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step) {
        for (int y = 0, position = -step; y < height; y++, position -= step, offset += stride) {
            int x = countLeftPixels(y, step);
            if (x >= width) return;
            long mask = -1L << (x << 3);
            int base = START + (position >> 5);
            long weight = position & 31;
            if (width == 4) {
                IntraLanes.setInt(target, offset, (IntraLanes.getInt(target, offset) & (int) ~mask) | (mixUpsampled(IntraLanes.getLong(edge, base), weight) & (int) mask));
            } else {
                IntraLanes.setLong(target, offset, (IntraLanes.getLong(target, offset) & ~mask) | (mixUpsampled(edge, base, weight) & mask));
            }
        }
    }

    @Override
    void predictColumns(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        int rows = Math.min(height, 8);
        for (int y = 0; y < height; y += 8, offset += stride << 3) {
            int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(y + rows - 1, aboveStep));
            // Columns with pixels from the left edge start at most 8 pixels in front of it. The limit is for the other ones of the same group, their pixels don't matter.
            int start = START + y;
            int limit = START - 8;
            for (int x = 0, position = step; x < columns; x += 4) {
                int index = Math.max(start + (position >> 6), limit);
                long column0 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column1 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column2 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                index = Math.max(start + (position >> 6), limit);
                long column3 = mix(IntraLanes.getLong(edge, index), IntraLanes.getLong(edge, index + 1), (position >> 1) & 31);
                position += step;
                transpose(target, offset + x, stride, rows, column0, column1, column2, column3);
            }
        }
    }

    @Override
    void predictColumnsUpsampled(byte[] target, int offset, int stride, int width, int height, byte[] edge, int step, int aboveStep) {
        int columns = (aboveStep == 0) ? width : Math.min(width, countLeftPixels(height - 1, aboveStep));
        int limit = START - 16;
        for (int x = 0, position = step; x < columns; x += 4) {
            long column0 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column1 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column2 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            long column3 = mixUpsampled(edge, Math.max(START + (position >> 5), limit), position & 31);
            position += step;
            transpose(target, offset + x, stride, height, column0, column1, column2, column3);
        }
    }

    /**
     * Writes four columns with four or eight pixels.
     */
    private static void transpose(byte[] target, int offset, int stride, int rows, long column0, long column1, long column2, long column3) {
        long even01 = (column0 & IntraLanes.EVEN) | ((column1 & IntraLanes.EVEN) << 8);
        long odd01 = ((column0 >>> 8) & IntraLanes.EVEN) | (column1 & IntraLanes.ODD);
        long even23 = (column2 & IntraLanes.EVEN) | ((column3 & IntraLanes.EVEN) << 8);
        long odd23 = ((column2 >>> 8) & IntraLanes.EVEN) | (column3 & IntraLanes.ODD);
        long rows04 = (even01 & IntraLanes.EVEN_LANES) | ((even23 & IntraLanes.EVEN_LANES) << 16);
        long rows15 = (odd01 & IntraLanes.EVEN_LANES) | ((odd23 & IntraLanes.EVEN_LANES) << 16);
        long rows26 = ((even01 >>> 16) & IntraLanes.EVEN_LANES) | (even23 & ~IntraLanes.EVEN_LANES);
        long rows37 = ((odd01 >>> 16) & IntraLanes.EVEN_LANES) | (odd23 & ~IntraLanes.EVEN_LANES);
        IntraLanes.setInt(target, offset, (int) rows04);
        IntraLanes.setInt(target, offset + stride, (int) rows15);
        IntraLanes.setInt(target, offset + (stride << 1), (int) rows26);
        IntraLanes.setInt(target, offset + (stride * 3), (int) rows37);
        if (rows == 4) return;
        offset += stride << 2;
        IntraLanes.setInt(target, offset, (int) (rows04 >>> 32));
        IntraLanes.setInt(target, offset + stride, (int) (rows15 >>> 32));
        IntraLanes.setInt(target, offset + (stride << 1), (int) (rows26 >>> 32));
        IntraLanes.setInt(target, offset + (stride * 3), (int) (rows37 >>> 32));
    }

}
