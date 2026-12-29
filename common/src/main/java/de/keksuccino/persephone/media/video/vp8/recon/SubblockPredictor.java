package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;

/**
 * The intra prediction modes of subblocks (section 12.3 of RFC 6386). The pixels around the subblock and the rows of the prediction are packed into ints and longs, with the first pixel in the
 * lowest bits.<br><br>
 *
 * Except for B_DC_PRED and B_TM_PRED, every predicted pixel is a weighted average of 2 or 3 neighbors in the row of pixels around the subblock. So the averages get calculated for the whole row at
 * once, and then all rows of the prediction are just parts of it.
 */
final class SubblockPredictor {

    private SubblockPredictor() {
    }

    /**
     * Predicts a subblock.
     *
     * @param above The 4 pixels above the subblock.
     * @param aboveRight The 4 pixels after them.
     * @param left The 4 pixels on the left, from the top to the bottom.
     * @param corner The pixel at the top left.
     */
    static void predict(int mode, int above, int aboveRight, int left, int corner, byte[] target, int offset, int stride) {
        switch (mode) {
            case Vp8Constants.B_DC_PRED -> {
                int row = ((sum(above) + sum(left) + 4) >> 3) * 0x01010101;
                setRows(target, offset, stride, row, row, row, row);
            }
            case Vp8Constants.B_TM_PRED -> predictTrueMotion(above, left, corner, target, offset, stride);
            case Vp8Constants.B_VE_PRED -> {
                // From the corner to the first pixel at the right
                long edge = corner | ((above & 0xFFFFFFFFL) << 8) | ((aboveRight & 0xFFL) << 40);
                int row = (int) IntraLanes.average3(edge, edge >>> 8, edge >>> 16);
                setRows(target, offset, stride, row, row, row, row);
            }
            case Vp8Constants.B_HE_PRED -> {
                // From the corner to the bottom, where the last pixel counts twice
                long edge = corner | ((left & 0xFFFFFFFFL) << 8) | ((left & 0xFF000000L) << 16);
                int column = (int) IntraLanes.average3(edge, edge >>> 8, edge >>> 16);
                setRows(target, offset, stride, (column & 0xFF) * 0x01010101, ((column >>> 8) & 0xFF) * 0x01010101, ((column >>> 16) & 0xFF) * 0x01010101, (column >>> 24) * 0x01010101);
            }
            case Vp8Constants.B_LD_PRED -> {
                long edge = (above & 0xFFFFFFFFL) | ((long) aboveRight << 32);
                // The last pixel counts twice
                long last = edge & 0xFF00000000000000L;
                long averages = IntraLanes.average3(edge, edge >>> 8, (edge >>> 16) | (last >>> 8));
                setRows(target, offset, stride, (int) averages, (int) (averages >>> 8), (int) (averages >>> 16), (int) (averages >>> 24));
            }
            case Vp8Constants.B_RD_PRED -> {
                long averages = IntraLanes.average3(leftEdge(left, corner, above), aboveEdge(left, corner, above), aboveEdge(left, corner, above) >>> 8);
                setRows(target, offset, stride, (int) (averages >>> 24), (int) (averages >>> 16), (int) (averages >>> 8), (int) averages);
            }
            case Vp8Constants.B_VR_PRED -> {
                long averages = IntraLanes.average3(leftEdge(left, corner, above), aboveEdge(left, corner, above), aboveEdge(left, corner, above) >>> 8);
                int row0 = (int) IntraLanes.average2((corner | ((long) above << 8)), above);
                int row1 = (int) (averages >>> 24);
                int row2 = (row0 << 8) | ((int) (averages >>> 16) & 0xFF);
                int row3 = (row1 << 8) | ((int) (averages >>> 8) & 0xFF);
                setRows(target, offset, stride, row0, row1, row2, row3);
            }
            case Vp8Constants.B_VL_PRED -> {
                long edge = (above & 0xFFFFFFFFL) | ((long) aboveRight << 32);
                long averages2 = IntraLanes.average2(edge, edge >>> 8);
                long averages3 = IntraLanes.average3(edge, edge >>> 8, edge >>> 16);
                // The last pixels of the lower two rows don't continue the pattern
                int row2 = ((int) (averages2 >>> 8) & 0xFFFFFF) | ((int) (averages3 >>> 32) << 24);
                int row3 = ((int) (averages3 >>> 8) & 0xFFFFFF) | ((int) (averages3 >>> 40) << 24);
                setRows(target, offset, stride, (int) averages2, (int) averages3, row2, row3);
            }
            case Vp8Constants.B_HD_PRED -> {
                long edge = leftEdge(left, corner, above);
                long averages3 = IntraLanes.average3(edge, aboveEdge(left, corner, above), aboveEdge(left, corner, above) >>> 8);
                // Both kinds of averages take turns, from the bottom to the top
                long pairs = interleave((int) IntraLanes.average2(edge, edge >>> 8), (int) averages3);
                int row0 = (int) (pairs >>> 48) | ((int) (averages3 >>> 32) << 16);
                setRows(target, offset, stride, row0, (int) (pairs >>> 32), (int) (pairs >>> 16), (int) pairs);
            }
            case Vp8Constants.B_HU_PRED -> {
                int last = left >>> 24;
                long edge = (left & 0xFFFFFFFFL) | ((long) (last * 0x01010101) << 32);
                long pairs = interleave((int) IntraLanes.average2(edge, edge >>> 8), (int) IntraLanes.average3(edge, edge >>> 8, edge >>> 16));
                setRows(target, offset, stride, (int) pairs, (int) (pairs >>> 16), (int) (pairs >>> 32), last * 0x01010101);
            }
            default -> throw new IllegalStateException("Invalid VP8 subblock mode");
        }
    }

    private static void setRows(byte[] target, int offset, int stride, int row0, int row1, int row2, int row3) {
        IntraLanes.setInt(target, offset, row0);
        IntraLanes.setInt(target, offset + stride, row1);
        IntraLanes.setInt(target, offset + (2 * stride), row2);
        IntraLanes.setInt(target, offset + (3 * stride), row3);
    }

    private static void predictTrueMotion(int above, int left, int corner, byte[] target, int offset, int stride) {
        // The bias of 256 is for the clamping
        long base = IntraLanes.spreadSwapped(above) + ((256 - corner) * IntraLanes.LANES);
        for (int y = 0; y < 4; y++) {
            IntraLanes.setInt(target, offset, IntraLanes.packSwapped(IntraLanes.clamp(base + ((left & 0xFF) * IntraLanes.LANES))));
            left >>>= 8;
            offset += stride;
        }
    }

    /**
     * The first 8 of the 9 pixels around the subblock: the ones on the left from the bottom to the top, the corner and the ones above.
     */
    private static long leftEdge(int left, int corner, int above) {
        return (Integer.reverseBytes(left) & 0xFFFFFFFFL) | ((long) corner << 32) | ((long) above << 40);
    }

    /**
     * The last 8 of the 9 pixels around the subblock, see {@link #leftEdge}.
     */
    private static long aboveEdge(int left, int corner, int above) {
        return ((Integer.reverseBytes(left) & 0xFFFFFFFFL) >>> 8) | ((long) corner << 24) | ((long) above << 32);
    }

    private static int sum(int pixels) {
        int sums = (pixels & 0x00FF00FF) + ((pixels >>> 8) & 0x00FF00FF);
        return (sums & 0xFFFF) + (sums >>> 16);
    }

    /**
     * Puts the pixels of two rows next to each other: the first one of a, the first one of b, the second one of a and so on.
     */
    private static long interleave(int a, int b) {
        return IntraLanes.spread(a) | (IntraLanes.spread(b) << 8);
    }

}
