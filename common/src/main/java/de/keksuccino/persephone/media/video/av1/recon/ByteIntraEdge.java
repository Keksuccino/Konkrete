package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

/**
 * An edge with one byte per pixel.
 */
final class ByteIntraEdge extends IntraEdge {

    /** Index of the first pixel. */
    static final int START = PIXELS_BEFORE;

    /** 256 for {@link IntraLanes#clamp(long)} and 0.5 for rounding, before a shift by 4. */
    private static final long UPSAMPLE_BIAS = ((256L << 4) + 8L) * IntraLanes.LANES;

    ByteIntraEdge() {
        super(1);
    }

    @Override
    void loadRow(byte[] source, int offset, int count, int length) {
        byte[] pixels = this.pixels;
        for (int i = 0; i < count; i += 8) {
            IntraLanes.setLong(pixels, START + i, IntraLanes.getLong(source, offset + i));
        }
        repeat(pixels, START + count, START + length, source[offset + count - 1] & 255);
    }

    @Override
    void loadColumn(byte[] source, int offset, int stride, int count, int length) {
        byte[] pixels = this.pixels;
        int last = source[offset + ((count - 1) * stride)] & 255;
        int i = 0;
        for (; i < (count - 4); i += 8, offset += stride << 3) {
            IntraLanes.setLong(pixels, START + i, IntraLanes.getColumn8(source, offset, stride));
        }
        if (i < count) IntraLanes.setInt(pixels, START + i, IntraLanes.getColumn4(source, offset, stride));
        repeat(pixels, START + count, START + length, last);
    }

    @Override
    void fill(int value, int length) {
        repeat(this.pixels, START, START + length, value);
    }

    /**
     * Repeats a pixel up to the end of an edge, and at least two times behind it. The filters need that. The number of pixels has to be a multiple of 4.
     */
    static void repeat(byte[] pixels, int from, int to, int value) {
        long values = value * IntraLanes.PIXELS;
        for (int i = from; i <= to; i += 8) {
            IntraLanes.setLong(pixels, i, values);
        }
    }

    @Override
    int getPixel(byte[] edge, int position) {
        return edge[START + position] & 255;
    }

    @Override
    void setPixel(byte[] edge, int position, int value) {
        edge[START + position] = (byte) value;
    }

    @Override
    void filterWeak(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 1);
            long values2 = IntraLanes.getLong(pixels, i + 1);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long even = a + (b << 1) + c + (2L * IntraLanes.LANES);
            long odd = b + (c << 1) + d + (2L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 2) & IntraLanes.EVEN) | ((odd << 6) & IntraLanes.ODD));
        }
    }

    @Override
    void filterMedium(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 1);
            long values2 = IntraLanes.getLong(pixels, i + 1);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long even = ((a + b + c) * 5L) + b + (8L * IntraLanes.LANES);
            long odd = ((b + c + d) * 5L) + c + (8L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 4) & IntraLanes.EVEN) | ((odd << 4) & IntraLanes.ODD));
        }
    }

    @Override
    void filterStrong(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 2);
            long values2 = IntraLanes.getLong(pixels, i);
            long values4 = IntraLanes.getLong(pixels, i + 2);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long e = values4 & IntraLanes.EVEN;
            long f = (values4 >>> 8) & IntraLanes.EVEN;
            long cd = c + d;
            long even = a + ((b + cd) << 1) + e + (4L * IntraLanes.LANES);
            long odd = b + ((cd + e) << 1) + f + (4L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 3) & IntraLanes.EVEN) | ((odd << 5) & IntraLanes.ODD));
        }
    }

    @Override
    void upsample(byte[] pixels, byte[] upsampled, int length) {
        for (int i = 0; i < length; i += 8) {
            long values0 = IntraLanes.getLong(pixels, START + i - 2);
            long values2 = IntraLanes.getLong(pixels, START + i);
            long values4 = IntraLanes.getLong(pixels, START + i + 2);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long e = values4 & IntraLanes.EVEN;
            long even = (((b + c) * 9L) - a - d) + UPSAMPLE_BIAS;
            long odd = (((c + d) * 9L) - b - e) + UPSAMPLE_BIAS;
            even = IntraLanes.clamp((even >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            odd = IntraLanes.clamp((odd >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            long between = even | (odd << 8);
            int position = START + (i << 1) - 1;
            IntraLanes.setLong(upsampled, position, IntraLanes.spread((int) between) | (IntraLanes.spread((int) values2) << 8));
            IntraLanes.setLong(upsampled, position + 8, IntraLanes.spread((int) (between >>> 32)) | (IntraLanes.spread((int) (values2 >>> 32)) << 8));
        }
    }

}
