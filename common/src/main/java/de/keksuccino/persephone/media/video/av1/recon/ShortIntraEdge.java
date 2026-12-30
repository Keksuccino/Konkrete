package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * An edge with 10 or 12 bits per pixel, which has two bytes for each of them.
 */
final class ShortIntraEdge extends IntraEdge {

    /** Index of the first byte of the first pixel. */
    static final int START = PIXELS_BEFORE * 2;

    /** All bits that a pixel can have. The shifts at the end of the filters move bits of the next lane into a lane, but only above these ones. */
    private static final long PIXELS = 0x0FFF * ShortLanes.LANES;
    /** 1024 and 0.5 for rounding, before a shift by 4. The sums are from -2046 to 18414 with 10 bits, and from -8190 to 16380 with 12 bits. */
    private static final long UPSAMPLE_BIAS = ((1024 << 4) + 8) * ShortLanes.LANES;
    /** Makes the bias as large as {@link ShortLanes#clampRarely} needs it. */
    private static final long CLAMP_BIAS = ShortLanes.TOP_BITS - (1024 * ShortLanes.LANES);

    /** If the pixels have 12 bits. */
    private final boolean deep;
    /** The highest value of a pixel in every lane. */
    private final long maximum;

    ShortIntraEdge(int bitDepth) {
        super(2);
        this.deep = bitDepth > 10;
        this.maximum = ((1 << bitDepth) - 1) * ShortLanes.LANES;
    }

    @Override
    void loadRow(byte[] source, int offset, int count, int length) {
        byte[] pixels = this.pixels;
        for (int i = 0; i < (count << 1); i += 8) {
            ShortLanes.setRow(pixels, START + i, ShortLanes.getRow(source, offset + i));
        }
        repeat(pixels, count, length, ShortLanes.getPixel(source, offset + ((count - 1) << 1)));
    }

    @Override
    void loadColumn(byte[] source, int offset, int stride, int count, int length) {
        byte[] pixels = this.pixels;
        int last = ShortLanes.getPixel(source, offset + ((count - 1) * stride));
        for (int i = 0; i < (count << 1); i += 8, offset += stride << 2) {
            ShortLanes.setRow(pixels, START + i, ShortLanes.getColumn(source, offset, stride));
        }
        repeat(pixels, count, length, last);
    }

    @Override
    void fill(int value, int length) {
        repeat(this.pixels, 0, length, value);
    }

    /**
     * Repeats a pixel up to the end of an edge, and at least two times behind it. The filters need that. The number of pixels has to be a multiple of 4.
     */
    static void repeat(byte[] pixels, int from, int to, int value) {
        long values = value * ShortLanes.LANES;
        for (int i = START + (from << 1), end = START + (to << 1); i <= end; i += 8) {
            ShortLanes.setRow(pixels, i, values);
        }
    }

    @Override
    int getPixel(byte[] edge, int position) {
        return ShortLanes.getPixel(edge, START + (position << 1));
    }

    @Override
    void setPixel(byte[] edge, int position, int value) {
        ShortLanes.setPixel(edge, START + (position << 1), value);
    }

    @Override
    void filterWeak(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + (length << 1)); i += 8) {
            long sum = ShortLanes.getRow(pixels, i - 2) + (ShortLanes.getRow(pixels, i) << 1) + ShortLanes.getRow(pixels, i + 2) + (2 * ShortLanes.LANES);
            ShortLanes.setRow(filtered, i, (sum >>> 2) & PIXELS);
        }
    }

    @Override
    void filterMedium(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + (length << 1)); i += 8) {
            long middle = ShortLanes.getRow(pixels, i);
            // At most 65528 with 12 bits, so it just fits into a lane
            long sum = ((ShortLanes.getRow(pixels, i - 2) + middle + ShortLanes.getRow(pixels, i + 2)) * 5) + middle + (8 * ShortLanes.LANES);
            ShortLanes.setRow(filtered, i, (sum >>> 4) & PIXELS);
        }
    }

    @Override
    void filterStrong(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + (length << 1)); i += 8) {
            long inner = ShortLanes.getRow(pixels, i - 2) + ShortLanes.getRow(pixels, i) + ShortLanes.getRow(pixels, i + 2);
            long sum = ShortLanes.getRow(pixels, i - 4) + (inner << 1) + ShortLanes.getRow(pixels, i + 4) + (4 * ShortLanes.LANES);
            ShortLanes.setRow(filtered, i, (sum >>> 3) & PIXELS);
        }
    }

    @Override
    void upsample(byte[] pixels, byte[] upsampled, int length) {
        for (int i = 0; i < (length << 1); i += 8) {
            long values = ShortLanes.getRow(pixels, START + i);
            long inner = ShortLanes.getRow(pixels, START + i - 2) + values;
            long outer = ShortLanes.getRow(pixels, START + i - 4) + ShortLanes.getRow(pixels, START + i + 2);
            long between;
            if (this.deep) {
                // 9 * inner doesn't fit into a lane, so 8 * inner / 16 gets calculated on its own, and only the rest of this division is part of the sum
                between = ((inner >>> 1) & PIXELS) + (((((inner & ShortLanes.LANES) << 3) + inner - outer + UPSAMPLE_BIAS) >>> 4) & PIXELS);
            } else {
                between = (((inner * 9) - outer + UPSAMPLE_BIAS) >>> 4) & PIXELS;
            }
            between = ShortLanes.clampRarely(between + CLAMP_BIAS, this.maximum);
            int position = START + (i << 1) - 2;
            ShortLanes.setRow(upsampled, position, spread(between) | (spread(values) << 16));
            ShortLanes.setRow(upsampled, position + 8, spread(between >>> 32) | (spread(values >>> 32) << 16));
        }
    }

    /** Moves the lanes 0 and 1 to the lanes 0 and 2. */
    private static long spread(long lanes) {
        return (lanes & 0xFFFFL) | ((lanes & 0xFFFF0000L) << 16);
    }

}
