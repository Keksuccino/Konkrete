package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;

/**
 * The intra prediction modes with an angle for pixels with one byte. It calculates eight pixels at once.
 */
final class ByteDirectionalIntraPredictor extends DirectionalIntraPredictor {

    ByteDirectionalIntraPredictor() {
        super(0);
    }

    @Override
    void extendEdge(int first, int count) {
        long pixels = (this.edge[first - 1] & 255) * IntraLanes.PIXELS;
        for (int n = first, end = first + count; n < end; n += 8) IntraLanes.setLong(this.edge, n, pixels);
    }

    @Override
    void average2(int first, int count) {
        for (int n = first, end = first + count; n < end; n += 8) {
            IntraLanes.setLong(this.averages2, n, IntraLanes.average2(IntraLanes.getLong(this.edge, n), IntraLanes.getLong(this.edge, n + 1)));
        }
    }

    @Override
    void average3(int first, int count) {
        for (int n = first, end = first + count; n < end; n += 8) {
            IntraLanes.setLong(this.averages3, n, IntraLanes.average3(IntraLanes.getLong(this.edge, n), IntraLanes.getLong(this.edge, n + 1), IntraLanes.getLong(this.edge, n + 2)));
        }
    }

    @Override
    void interleave(int count) {
        for (int n = 0; n < count; n += 4) {
            long a = IntraLanes.getInt(this.edge, n);
            long b = IntraLanes.getInt(this.edge, n + 1);
            long c = IntraLanes.getInt(this.edge, n + 2);
            IntraLanes.setLong(this.line, 2 * n, IntraLanes.spread((int) IntraLanes.average2(a, b)) | (IntraLanes.spread((int) IntraLanes.average3(a, b, c)) << 8));
        }
    }

}
