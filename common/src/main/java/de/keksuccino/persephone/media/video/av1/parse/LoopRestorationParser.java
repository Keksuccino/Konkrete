package de.keksuccino.persephone.media.video.av1.parse;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.entropy.Cdfs;
import de.keksuccino.persephone.media.video.av1.entropy.RangeDecoder;
import de.keksuccino.persephone.media.video.av1.filter.RestorationInfo;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the parameters of loop restoration units (sections 5.11.57 and 5.11.58 of the specification). Loop restoration is the last filter that runs over a frame, and a unit
 * is a part of a plane with its own filter. The parameters are part of the superblock that the top left corner of the unit is in.
 */
final class LoopRestorationParser {

    private static final int SGRPROJ_PARAMS_BITS = 4;
    private static final int SGRPROJ_PRJ_SUBEXP_K = 4;
    private static final int SGRPROJ_PRJ_BITS = 7;
    private static final int[] WIENER_TAPS_MID = {3, -7, 15};
    private static final int[] WIENER_TAPS_MIN = {-5, -23, -17};
    private static final int[] WIENER_TAPS_MAX = {10, 8, 46};
    private static final int[] WIENER_TAPS_K = {1, 2, 3};
    private static final int[] SGRPROJ_XQD_MID = {-32, 31};
    private static final int[] SGRPROJ_XQD_MIN = {-96, -32};
    private static final int[] SGRPROJ_XQD_MAX = {31, 95};
    // The first sets that don't use the first (radius 2) and the second (radius 1) filter: radius 0 in Sgr_Params
    private static final int FIRST_SET_WITHOUT_FILTER_0 = 10;
    private static final int FIRST_SET_WITHOUT_FILTER_1 = 14;

    private final RangeDecoder decoder;

    private FrameHeader header;
    private RestorationInfo restoration;
    private int planes;
    private int superblockSize4;
    // RefLrWiener, flat: [plane][pass * 3 + coefficient], and RefSgrXqd
    private final int[][] wienerReferences = new int[3][6];
    private final int[][] selfGuidedReferences = new int[3][2];

    LoopRestorationParser(@NotNull RangeDecoder decoder) {
        this.decoder = decoder;
    }

    void startTile(@NotNull DecodingFrame frame) {
        this.header = frame.header;
        this.restoration = frame.restoration;
        this.planes = frame.sequence.numPlanes;
        this.superblockSize4 = frame.superblockSize4;
        for (int plane = 0; plane < 3; plane++) {
            System.arraycopy(WIENER_TAPS_MID, 0, this.wienerReferences[plane], 0, 3);
            System.arraycopy(WIENER_TAPS_MID, 0, this.wienerReferences[plane], 3, 3);
            System.arraycopy(SGRPROJ_XQD_MID, 0, this.selfGuidedReferences[plane], 0, 2);
        }
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    void clearFrame() {
        this.restoration = null;
    }

    /** Reads the parameters of all units that start in a superblock (read_lr). */
    void readSuperblock(int miRow, int miCol) {
        FrameHeader header = this.header;
        for (int plane = 0; plane < this.planes; plane++) {
            if (header.frameRestorationType[plane] == Av1Constants.RESTORE_NONE) continue;
            int miWidth = (plane == 0) ? 4 : (4 >> header.sequence.subsamplingX);
            int miHeight = (plane == 0) ? 4 : (4 >> header.sequence.subsamplingY);
            int unitSize = header.loopRestorationSize[plane];
            int rowStart = ((miRow * miHeight) + unitSize - 1) / unitSize;
            int rowEnd = Math.min(this.restoration.unitRows(plane), (((miRow + this.superblockSize4) * miHeight) + unitSize - 1) / unitSize);
            int numerator = header.useSuperres ? (miWidth * header.superresDenom) : miWidth;
            int denominator = header.useSuperres ? (unitSize * Av1Constants.SUPERRES_NUM) : unitSize;
            int columnStart = ((miCol * numerator) + denominator - 1) / denominator;
            int columnEnd = Math.min(this.restoration.unitColumns(plane), (((miCol + this.superblockSize4) * numerator) + denominator - 1) / denominator);
            for (int row = rowStart; row < rowEnd; row++) {
                for (int column = columnStart; column < columnEnd; column++) {
                    this.readUnit(plane, row, column, header.frameRestorationType[plane]);
                }
            }
        }
    }

    /**
     * Reads which filter a unit uses (none, Wiener or self-guided) and its parameters, and stores them in the {@link RestorationInfo} of the frame (read_lr_unit).
     *
     * @param row Row of the unit in the plane, counted in units and not in blocks. The same goes for {@code column}.
     * @param frameType One of the RESTORE constants, from {@link FrameHeader#frameRestorationType}.
     */
    private void readUnit(int plane, int row, int column, int frameType) {
        int type = switch (frameType) {
            case Av1Constants.RESTORE_WIENER -> this.decoder.bool(Cdfs.USE_WIENER) ? Av1Constants.RESTORE_WIENER : Av1Constants.RESTORE_NONE;
            case Av1Constants.RESTORE_SGRPROJ -> this.decoder.bool(Cdfs.USE_SGRPROJ) ? Av1Constants.RESTORE_SGRPROJ : Av1Constants.RESTORE_NONE;
            default -> this.decoder.symbol(Cdfs.RESTORATION_TYPE, 3);
        };
        if (type == Av1Constants.RESTORE_WIENER) {
            this.readWiener(plane, row, column);
        } else if (type == Av1Constants.RESTORE_SGRPROJ) {
            this.readSelfGuided(plane, row, column);
        } else {
            this.restoration.setNone(plane, row, column);
        }
    }

    private void readWiener(int plane, int row, int column) {
        int[] taps = this.wienerReferences[plane];
        int first = (plane == 0) ? 0 : 1;
        for (int pass = 0; pass < 6; pass += 3) {
            for (int i = first; i < 3; i++) {
                taps[pass + i] = this.readSignedSubexp(WIENER_TAPS_MIN[i], WIENER_TAPS_MAX[i] + 1, WIENER_TAPS_K[i], taps[pass + i]);
            }
        }
        // Chroma filters don't have the outer tap
        this.restoration.setWiener(plane, row, column, (plane == 0) ? taps[0] : 0, taps[1], taps[2], (plane == 0) ? taps[3] : 0, taps[4], taps[5]);
    }

    private void readSelfGuided(int plane, int row, int column) {
        int[] references = this.selfGuidedReferences[plane];
        int set = this.decoder.literal(SGRPROJ_PARAMS_BITS);
        int xqd0 = 0;
        if ((set < FIRST_SET_WITHOUT_FILTER_0) || (set >= FIRST_SET_WITHOUT_FILTER_1)) {
            xqd0 = this.readSignedSubexp(SGRPROJ_XQD_MIN[0], SGRPROJ_XQD_MAX[0] + 1, SGRPROJ_PRJ_SUBEXP_K, references[0]);
        }
        references[0] = xqd0;
        int xqd1;
        if (set < FIRST_SET_WITHOUT_FILTER_1) {
            xqd1 = this.readSignedSubexp(SGRPROJ_XQD_MIN[1], SGRPROJ_XQD_MAX[1] + 1, SGRPROJ_PRJ_SUBEXP_K, references[1]);
        } else {
            xqd1 = Math.max(SGRPROJ_XQD_MIN[1], Math.min(SGRPROJ_XQD_MAX[1], (1 << SGRPROJ_PRJ_BITS) - xqd0));
        }
        references[1] = xqd1;
        this.restoration.setSelfGuided(plane, row, column, set, xqd0, xqd1);
    }

    /**
     * Reads a signed number (decode_signed_subexp_with_ref_bool). The closer it is to {@code reference}, the fewer bits it needs.
     *
     * @param low The smallest possible number.
     * @param high The largest possible number + 1.
     * @param k How many bits the closest numbers need, see {@link #readSubexp}.
     * @param reference The same parameter of the last unit in the tile that had this filter in this plane, or a fixed start value if there is none yet.
     */
    private int readSignedSubexp(int low, int high, int k, int reference) {
        int max = high - low;
        reference -= low;
        int value = this.readSubexp(max, k);
        if ((reference << 1) <= max) return inverseRecenter(reference, value) + low;
        return max - 1 - inverseRecenter(max - 1 - reference, value) + low;
    }

    private static int inverseRecenter(int reference, int value) {
        if (value > (2 * reference)) return value;
        return ((value & 1) != 0) ? (reference - ((value + 1) >> 1)) : (reference + (value >> 1));
    }

    /**
     * Reads a number from 0 to {@code symbols - 1} (decode_subexp_bool). Small numbers need fewer bits.
     *
     * @param k The numbers are split into ranges that get larger and larger. This is how many bits a number inside of the first range has.
     */
    private int readSubexp(int symbols, int k) {
        int start = 0;
        for (int i = 0; ; i++) {
            int bits = (i == 0) ? k : (k + i - 1);
            int size = 1 << bits;
            if (symbols <= (start + (3 * size))) return this.decoder.uniform(symbols - start) + start;
            if (this.decoder.bit() == 0) return this.decoder.literal(bits) + start;
            start += size;
        }
    }

}
