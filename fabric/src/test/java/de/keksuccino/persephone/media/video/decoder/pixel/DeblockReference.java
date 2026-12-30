package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;

/**
 * The deblocking filters of all codecs for a single line of pixels across an edge, exactly like the specifications describe them: sections 7.14.6.2 to 7.14.6.4 for AV1, section 8.8 for VP9, and section 15 of RFC 6386
 * for VP8.
 */
final class DeblockReference {

    /** Number of pixels in a line: p7 to p0 and q0 to q7. */
    static final int LENGTH = 16;

    private final int bitDepth;

    DeblockReference(int bitDepth) {
        this.bitDepth = bitDepth;
    }

    /**
     * Returns the filtered line. The limits are the ones for 8 bits.
     *
     * @param v The pixels from p7 at 0 to p0 at 7, and from q0 at 8 to q7 at 15.
     */
    int @NotNull [] filter(@NotNull DeblockType type, int @NotNull [] v, int limit, int edgeLimit, int varianceLimit) {
        int extraBits = this.bitDepth - 8;
        limit <<= extraBits;
        edgeLimit <<= extraBits;
        varianceLimit <<= extraBits;
        int seen = (type == DeblockType.AV1_4) ? 2 : ((type == DeblockType.AV1_6) ? 3 : 4);
        for (int i = 1; i < seen; i++) {
            if ((Math.abs(v[7 - i] - v[8 - i]) > limit) || (Math.abs(v[8 + i] - v[7 + i]) > limit)) return v;
        }
        if (((Math.abs(v[7] - v[8]) * 2) + (Math.abs(v[6] - v[9]) / 2)) > edgeLimit) return v;
        boolean highVariance = (Math.abs(v[6] - v[7]) > varianceLimit) || (Math.abs(v[9] - v[8]) > varianceLimit);
        int[] result = v.clone();
        boolean wide = (type != DeblockType.AV1_4) && (type != DeblockType.NARROW) && (type != DeblockType.VP8_MACROBLOCK);
        if (wide && this.isFlat(v, 1, seen)) {
            int outer = (type == DeblockType.AV1_14) ? 7 : ((type == DeblockType.VP9_16) ? 8 : 0);
            if ((outer > 0) && this.isFlat(v, 4, outer)) average(v, result, outer - 1, 4, type == DeblockType.AV1_14);
            else average(v, result, seen - 1, 3, type == DeblockType.AV1_6);
        } else if ((type == DeblockType.VP8_MACROBLOCK) && !highVariance) {
            int filter = this.clampSigned(this.clampSigned(v[6] - v[9]) + (3 * (v[8] - v[7])));
            for (int i = 0; i < 3; i++) {
                int change = ((filter * (27 - (9 * i))) + 63) >> 7;
                result[7 - i] = this.clampPixel(v[7 - i] + change);
                result[8 + i] = this.clampPixel(v[8 + i] - change);
            }
        } else {
            boolean outerTaps = highVariance || (type == DeblockType.VP8_MACROBLOCK);
            int filter = this.clampSigned((outerTaps ? this.clampSigned(v[6] - v[9]) : 0) + (3 * (v[8] - v[7])));
            int filter1 = this.clampSigned(filter + 4) >> 3;
            result[8] = this.clampPixel(v[8] - filter1);
            result[7] = this.clampPixel(v[7] + (this.clampSigned(filter + 3) >> 3));
            if (!outerTaps) {
                result[9] = this.clampPixel(v[9] - ((filter1 + 1) >> 1));
                result[6] = this.clampPixel(v[6] + ((filter1 + 1) >> 1));
            }
        }
        return result;
    }

    /** The limit of the differences between neighbor pixels on the same side of the edge (limit). */
    static int getLimit(int sharpness, int level) {
        int limit = level >> ((sharpness > 4) ? 2 : ((sharpness > 0) ? 1 : 0));
        if (sharpness > 0) limit = Math.min(limit, 9 - sharpness);
        return Math.max(1, limit);
    }

    private boolean isFlat(int[] v, int first, int end) {
        int limit = 1 << (this.bitDepth - 8);
        for (int i = first; i < end; i++) {
            if ((Math.abs(v[7 - i] - v[7]) > limit) || (Math.abs(v[8 + i] - v[8]) > limit)) return false;
        }
        return true;
    }

    /**
     * @param n Number of pixels that change on each side.
     * @param doubleNeighbors If not only the pixel itself counts twice, but also the two next to it.
     */
    private static void average(int[] v, int[] result, int n, int log2, boolean doubleNeighbors) {
        for (int i = 8 - n; i < (8 + n); i++) {
            int sum = 1 << (log2 - 1);
            for (int j = -n; j <= n; j++) {
                int weight = ((j == 0) || (doubleNeighbors && (Math.abs(j) == 1))) ? 2 : 1;
                sum += weight * v[Math.max(7 - n, Math.min(8 + n, i + j))];
            }
            result[i] = sum >> log2;
        }
    }

    private int clampSigned(int value) {
        int half = 1 << (this.bitDepth - 1);
        return Math.max(-half, Math.min(half - 1, value));
    }

    private int clampPixel(int value) {
        return Math.max(0, Math.min((1 << this.bitDepth) - 1, value));
    }

}
