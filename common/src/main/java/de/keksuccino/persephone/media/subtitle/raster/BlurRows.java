package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.util.ByteAccess;


/**
 * The steps of a gaussian blur for single rows. Besides the masks with their 8 bits per pixel, all pixels have 16 bits, where 16320 (255 * 64) is completely covered. All positions are indexes of bytes, also for these pixels.<br><br>
 *
 * Four of these pixels fit into a long. Their two highest bits are always free, so up to four pixels can be added without getting into the pixel next to them. All loops can write a few pixels more than they should, which are
 * always 0 because there is nothing in the source either.
 */
final class BlurRows {

    /** The value 1 in all four pixels of a long. */
    private static final long ONE = PixelLanes.ONE;
    /** The first and the third pixel of a long. That leaves 16 free bits above both. */
    private static final long EVEN_PIXELS = 0x0000FFFF0000FFFFL;
    private static final long HALF_OF_EVEN = 0x0000800000008000L;
    /** Bits that stay after moving all four pixels by one or two bits. */
    private static final long AFTER_HALVING = 0x7FFF7FFF7FFF7FFFL;
    private static final long AFTER_QUARTERING = 0x3FFF3FFF3FFF3FFFL;
    /** What gets added before the lowest 6 bits get lost. A pattern of different numbers instead of always 32 hides the steps in soft gradients. The first two are for even rows. */
    private static final long[] DITHER = {8L | (40L << 16) | (8L << 32) | (40L << 48), 56L | (24L << 16) | (56L << 32) | (24L << 48)};

    private BlurRows() {
    }

    /**
     * Turns four bytes into four pixels.
     */
    private static long unpack(int bytes) {
        long pixels = bytes & 0xFFFFFFFFL;
        pixels = (pixels | (pixels << 16)) & EVEN_PIXELS;
        return ((pixels | (pixels << 8)) & PixelLanes.LOW_BYTES) << 6;
    }

    /**
     * Turns two times four numbers below 256 into eight bytes.
     */
    private static long pack(long a, long b) {
        a = (a | (a >>> 8)) & EVEN_PIXELS;
        b = (b | (b >>> 8)) & EVEN_PIXELS;
        return ((a | (a >>> 16)) & 0xFFFFFFFFL) | ((b | (b >>> 16)) << 32);
    }

    /**
     * Copies a row of a mask.
     */
    static void unpack(byte[] source, int position, byte[] target, int targetPosition, int width) {
        for (int x = 0; x < width; x += 4) ByteAccess.LONGS.set(target, targetPosition + (x * 2), unpack((int) ByteAccess.INTS.get(source, position + x)));
    }

    /**
     * Writes a finished row into a mask.
     */
    static void pack(byte[] source, int position, byte[] target, int targetPosition, int width, int row) {
        long dither = DITHER[row & 1];
        for (int x = 0; x < width; x += 8) {
            long a = (((long) ByteAccess.LONGS.get(source, position + (x * 2)) + dither) >>> 6) & PixelLanes.LOW_BYTES;
            long b = (((long) ByteAccess.LONGS.get(source, position + (x * 2) + 8) + dither) >>> 6) & PixelLanes.LOW_BYTES;
            ByteAccess.LONGS.set(target, targetPosition + x, pack(a, b));
        }
    }

    /**
     * Calculates one row of an image with half of the height, out of the six rows of a mask around it.
     *
     * @param position The first pixel of the first of these rows. For the next row of the result, it's two rows further down.
     */
    static void shrinkMask(byte[] source, int position, int stride, byte[] target, int targetPosition, int width) {
        for (int x = 0; x < width; x += 8) {
            long a = (long) ByteAccess.LONGS.get(source, position + x);
            long b = (long) ByteAccess.LONGS.get(source, position + stride + x);
            long c = (long) ByteAccess.LONGS.get(source, position + (2 * stride) + x);
            long d = (long) ByteAccess.LONGS.get(source, position + (3 * stride) + x);
            long e = (long) ByteAccess.LONGS.get(source, position + (4 * stride) + x);
            long f = (long) ByteAccess.LONGS.get(source, position + (5 * stride) + x);
            long even = 0L;
            long odd = 0L;
            if ((a | b | c | d | e | f) != 0L) {
                even = shrinkBytes(a & PixelLanes.LOW_BYTES, b & PixelLanes.LOW_BYTES, c & PixelLanes.LOW_BYTES, d & PixelLanes.LOW_BYTES, e & PixelLanes.LOW_BYTES, f & PixelLanes.LOW_BYTES);
                odd = shrinkBytes((a >>> 8) & PixelLanes.LOW_BYTES, (b >>> 8) & PixelLanes.LOW_BYTES, (c >>> 8) & PixelLanes.LOW_BYTES, (d >>> 8) & PixelLanes.LOW_BYTES, (e >>> 8) & PixelLanes.LOW_BYTES, (f >>> 8) & PixelLanes.LOW_BYTES);
            }
            ByteAccess.LONGS.set(target, targetPosition + (x * 2), spread(even) | (spread(odd) << 16));
            ByteAccess.LONGS.set(target, targetPosition + (x * 2) + 8, spread(even >>> 32) | (spread(odd >>> 32) << 16));
        }
    }

    private static long shrinkBytes(long a, long b, long c, long d, long e, long f) {
        return ((a + f) + ((b + e) * 5L) + ((c + d) * 10L)) << 1;
    }

    /**
     * Moves the lower two pixels to the first and the third place.
     */
    private static long spread(long pixels) {
        pixels &= 0xFFFFFFFFL;
        return (pixels | (pixels << 16)) & EVEN_PIXELS;
    }

    /**
     * Calculates one row of an image with half of the height, out of the six rows around it.
     *
     * @param position The first pixel of the first of these rows. For the next row of the result, it's two rows further down.
     */
    static void shrinkRows(byte[] source, int position, int stride, byte[] target, int targetPosition, int width) {
        for (int x = 0; x < (width * 2); x += 8) {
            long a = (long) ByteAccess.LONGS.get(source, position + x);
            long b = (long) ByteAccess.LONGS.get(source, position + stride + x);
            long c = (long) ByteAccess.LONGS.get(source, position + (2 * stride) + x);
            long d = (long) ByteAccess.LONGS.get(source, position + (3 * stride) + x);
            long e = (long) ByteAccess.LONGS.get(source, position + (4 * stride) + x);
            long f = (long) ByteAccess.LONGS.get(source, position + (5 * stride) + x);
            // The same as (a + 5 * b + 10 * c + 10 * d + 5 * e + f) / 32, but no step needs more than 16 bits
            long sum = ((a + b + e + f) >>> 1) & AFTER_HALVING;
            sum = ((sum + c + d) >>> 1) & AFTER_HALVING;
            sum = ((sum + b + e) >>> 1) & AFTER_HALVING;
            ByteAccess.LONGS.set(target, targetPosition + x, ((sum + c + d + (2L * ONE)) >>> 2) & AFTER_QUARTERING);
        }
    }

    /**
     * Scales a row down to half of its width.
     *
     * @param position The pixel that is the last but one of the six pixels for the first result. The four pixels in front of it have to exist too.
     * @param width The width of the result.
     */
    static void shrinkRow(byte[] source, int position, byte[] target, int targetPosition, int width) {
        int a = getPixel(source, position - 8);
        int b = getPixel(source, position - 6);
        int c = getPixel(source, position - 4);
        int d = getPixel(source, position - 2);
        for (int x = 0; x < width; x++) {
            int next = (int) ByteAccess.INTS.get(source, position + (x * 4));
            int e = next & 0xFFFF;
            int f = next >>> 16;
            ByteAccess.SHORTS.set(target, targetPosition + (x * 2), (short) ((a + f + (5 * (b + e)) + (10 * (c + d)) + 16) >> 5));
            a = c;
            b = d;
            c = e;
            d = f;
        }
    }

    private static int getPixel(byte[] source, int position) {
        return (short) ByteAccess.SHORTS.get(source, position);
    }

    /**
     * Scales a row up to double of its width.
     *
     * @param position The last one of the three pixels for the first two results. The two pixels in front of it have to exist too.
     * @param width The width of the result.
     */
    static void expandRow(byte[] source, int position, byte[] target, int targetPosition, int width) {
        for (int x = 0; x < (width * 2); x += 16) {
            int center = position + (x >> 1);
            long a = (long) ByteAccess.LONGS.get(source, center - 4);
            long b = (long) ByteAccess.LONGS.get(source, center - 2);
            long c = (long) ByteAccess.LONGS.get(source, center);
            long sum = expandCenter(a, b, c);
            long even = expand(sum, a, b);
            long odd = expand(sum, c, b);
            ByteAccess.LONGS.set(target, targetPosition + x, spread(even) | (spread(odd) << 16));
            ByteAccess.LONGS.set(target, targetPosition + x + 8, spread(even >>> 32) | (spread(odd >>> 32) << 16));
        }
    }

    /**
     * Calculates two rows of an image with double of the height, out of the three rows around them. These have the weights 5, 10, 1 for the first one, and 1, 10, 5 for the second one.
     *
     * @param position The first pixel of the first of the three rows. For the next two rows of the result, it's one row further down.
     */
    static void expandRows(byte[] source, int position, int stride, byte[] target, int targetPosition, int targetStride, int width) {
        for (int x = 0; x < (width * 2); x += 8) {
            long a = (long) ByteAccess.LONGS.get(source, position + x);
            long b = (long) ByteAccess.LONGS.get(source, position + stride + x);
            long c = (long) ByteAccess.LONGS.get(source, position + (2 * stride) + x);
            long sum = expandCenter(a, b, c);
            ByteAccess.LONGS.set(target, targetPosition + x, expand(sum, a, b));
            ByteAccess.LONGS.set(target, targetPosition + targetStride + x, expand(sum, c, b));
        }
    }

    /**
     * The part that both results have in common. After that, only {@link #expand} is missing, with the pixel that is closer to the result.
     */
    private static long expandCenter(long a, long b, long c) {
        return (((((a + c) >>> 1) & AFTER_HALVING) + b) >>> 1) & AFTER_HALVING;
    }

    private static long expand(long sum, long outer, long center) {
        return (((((sum + outer) >>> 1) & AFTER_HALVING) + center + ONE) >>> 1) & AFTER_HALVING;
    }

    /**
     * The same as {@link #expandRows}, but directly into a mask.
     */
    static void expandToMask(byte[] source, int position, int stride, byte[] target, int targetPosition, int targetStride, int width) {
        long firstDither = DITHER[0] * 2L;
        long secondDither = DITHER[1] * 2L;
        for (int x = 0; x < width; x += 8) {
            long a = (long) ByteAccess.LONGS.get(source, position + (x * 2));
            long b = (long) ByteAccess.LONGS.get(source, position + stride + (x * 2));
            long c = (long) ByteAccess.LONGS.get(source, position + (2 * stride) + (x * 2));
            long d = (long) ByteAccess.LONGS.get(source, position + (x * 2) + 8);
            long e = (long) ByteAccess.LONGS.get(source, position + stride + (x * 2) + 8);
            long f = (long) ByteAccess.LONGS.get(source, position + (2 * stride) + (x * 2) + 8);
            if ((a | b | c | d | e | f) == 0L) {
                ByteAccess.LONGS.set(target, targetPosition + x, 0L);
                ByteAccess.LONGS.set(target, targetPosition + targetStride + x, 0L);
                continue;
            }
            long left = expandCenter(a, b, c);
            long right = expandCenter(d, e, f);
            ByteAccess.LONGS.set(target, targetPosition + x, pack(expandToBytes(left, a, b + firstDither), expandToBytes(right, d, e + firstDither)));
            ByteAccess.LONGS.set(target, targetPosition + targetStride + x, pack(expandToBytes(left, c, b + secondDither), expandToBytes(right, f, e + secondDither)));
        }
    }

    private static long expandToBytes(long sum, long outer, long center) {
        return (((((sum + outer) >>> 1) & AFTER_HALVING) + center) >>> 7) & PixelLanes.LOW_BYTES;
    }

    /**
     * Applies the filter of a kernel, horizontally or vertically. Where all pixels are the same, nothing has to be calculated. That's most of the area inside and outside of shapes.
     *
     * @param position The pixel at the center of the filter for the first result.
     * @param step How many bytes the pixels of the filter are away from each other: 2 for pixels next to each other, or the stride for pixels below each other.
     */
    static void filter(byte[] source, int position, int step, BlurKernel kernel, byte[] target, int targetPosition, int width) {
        long w0 = kernel.weights[0];
        long w1 = kernel.weights[1];
        long w2 = kernel.weights[2];
        if (kernel.radius > 2) {
            filterWide(source, position, step, kernel, target, targetPosition, width);
            return;
        }
        for (int x = 0; x < (width * 2); x += 8) {
            long p0 = (long) ByteAccess.LONGS.get(source, position + x);
            long p1 = getPair(source, position - step + x, position + step + x);
            long p2 = getPair(source, position - (2 * step) + x, position + (2 * step) + x);
            if ((((p0 << 1) ^ p1) | (p1 ^ p2)) == 0L) {
                ByteAccess.LONGS.set(target, targetPosition + x, p0);
                continue;
            }
            long even = sum(p0, p1, p2, w0, w1, w2);
            long odd = sum(p0 >>> 16, p1 >>> 16, p2 >>> 16, w0, w1, w2);
            ByteAccess.LONGS.set(target, targetPosition + x, join(even, odd));
        }
    }

    /**
     * The same as {@link #filter} for kernels with a larger radius.
     */
    private static void filterWide(byte[] source, int position, int step, BlurKernel kernel, byte[] target, int targetPosition, int width) {
        long w0 = kernel.weights[0];
        long w1 = kernel.weights[1];
        long w2 = kernel.weights[2];
        long w3 = kernel.weights[3];
        long w4 = kernel.weights[4];
        long w5 = kernel.weights[5];
        for (int x = 0; x < (width * 2); x += 8) {
            long p0 = (long) ByteAccess.LONGS.get(source, position + x);
            long p1 = getPair(source, position - step + x, position + step + x);
            long p2 = getPair(source, position - (2 * step) + x, position + (2 * step) + x);
            long p3 = getPair(source, position - (3 * step) + x, position + (3 * step) + x);
            long p4 = getPair(source, position - (4 * step) + x, position + (4 * step) + x);
            long p5 = (w5 != 0L) ? getPair(source, position - (5 * step) + x, position + (5 * step) + x) : p4;
            if ((((p0 << 1) ^ p1) | (p1 ^ p2) | (p1 ^ p3) | (p1 ^ p4) | (p1 ^ p5)) == 0L) {
                ByteAccess.LONGS.set(target, targetPosition + x, p0);
                continue;
            }
            long even = sum(p0, p1, p2, w0, w1, w2) + ((p3 & EVEN_PIXELS) * w3) + ((p4 & EVEN_PIXELS) * w4);
            long odd = sum(p0 >>> 16, p1 >>> 16, p2 >>> 16, w0, w1, w2) + (((p3 >>> 16) & EVEN_PIXELS) * w3) + (((p4 >>> 16) & EVEN_PIXELS) * w4);
            if (w5 != 0L) {
                even += (p5 & EVEN_PIXELS) * w5;
                odd += ((p5 >>> 16) & EVEN_PIXELS) * w5;
            }
            ByteAccess.LONGS.set(target, targetPosition + x, join(even, odd));
        }
    }

    /**
     * Pixels with the same distance from the center have the same weight, so they get added first.
     */
    private static long getPair(byte[] source, int first, int second) {
        return (long) ByteAccess.LONGS.get(source, first) + (long) ByteAccess.LONGS.get(source, second);
    }

    /**
     * The weighted sum of the first and the third pixel of a long, with 16 bits behind the decimal point.
     */
    private static long sum(long p0, long p1, long p2, long w0, long w1, long w2) {
        return ((p0 & EVEN_PIXELS) * w0) + ((p1 & EVEN_PIXELS) * w1) + ((p2 & EVEN_PIXELS) * w2) + HALF_OF_EVEN;
    }

    /**
     * Rounds two sums and puts their pixels together again.
     */
    private static long join(long even, long odd) {
        return ((even >>> 16) & EVEN_PIXELS) | (odd & ~EVEN_PIXELS);
    }

}
