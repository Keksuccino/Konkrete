package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;

/**
 * The intra prediction modes with an angle for pixels with 10 and 12 bits, which have two bytes. It calculates four pixels at once, in the lanes of {@link ShortLanes}. No sum has more than 14 bits, so there is
 * always enough space.
 */
final class ShortDirectionalIntraPredictor extends DirectionalIntraPredictor {

    /** All bits that a pixel can have. The shifts at the end of the averages move bits of the next lane into a lane, but only above these ones. */
    private static final long PIXELS = 0x0FFF * ShortLanes.LANES;

    ShortDirectionalIntraPredictor() {
        super(1);
    }

    @Override
    void extendEdge(int first, int count) {
        long pixels = ShortLanes.getPixel(this.edge, (first - 1) << 1) * ShortLanes.LANES;
        for (int n = first, end = first + count; n < end; n += 4) ShortLanes.setRow(this.edge, n << 1, pixels);
    }

    private static long average2(long a, long b) {
        return ((a + b + ShortLanes.LANES) >>> 1) & PIXELS;
    }

    private static long average3(long a, long b, long c) {
        return ((a + (b << 1) + c + (2 * ShortLanes.LANES)) >>> 2) & PIXELS;
    }

    @Override
    void average2(int first, int count) {
        for (int n = first << 1, end = (first + count) << 1; n < end; n += 8) {
            ShortLanes.setRow(this.averages2, n, average2(ShortLanes.getRow(this.edge, n), ShortLanes.getRow(this.edge, n + 2)));
        }
    }

    @Override
    void average3(int first, int count) {
        for (int n = first << 1, end = (first + count) << 1; n < end; n += 8) {
            ShortLanes.setRow(this.averages3, n, average3(ShortLanes.getRow(this.edge, n), ShortLanes.getRow(this.edge, n + 2), ShortLanes.getRow(this.edge, n + 4)));
        }
    }

    @Override
    void interleave(int count) {
        for (int n = 0; n < (count << 1); n += 8) {
            long a = ShortLanes.getRow(this.edge, n);
            long b = ShortLanes.getRow(this.edge, n + 2);
            long pairs = average2(a, b);
            long triples = average3(a, b, ShortLanes.getRow(this.edge, n + 4));
            ShortLanes.setRow(this.line, 2 * n, spread(pairs) | (spread(triples) << 16));
            ShortLanes.setRow(this.line, (2 * n) + 8, spread(pairs >>> 32) | (spread(triples >>> 32) << 16));
        }
    }

    /** Moves the lanes 0 and 1 to the lanes 0 and 2. */
    private static long spread(long lanes) {
        return (lanes & 0xFFFFL) | ((lanes & 0xFFFF0000L) << 16);
    }

}
