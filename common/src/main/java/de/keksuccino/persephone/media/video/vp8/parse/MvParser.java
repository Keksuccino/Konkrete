package de.keksuccino.persephone.media.video.vp8.parse;

import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.Vp8Tables;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Parses the modes and motion vectors of inter macroblocks (sections 16.2 to 16.4 and 17 of RFC 6386), and keeps the ones of the neighbors that later macroblocks need. Motion vectors are packed
 * into ints, see {@link MacroblockCommands#packMv(int, int)}.
 */
final class MvParser {

    // Positions in the probabilities of a component of a motion vector (section 17.2)
    private static final int IS_SHORT = 0;
    private static final int SIGN = 1;
    private static final int SHORT_TREE = 2;
    private static final int LONG_BITS = 9;
    private static final int COMPONENT_PROBABILITIES = 19;
    /** Number of bits of long components. */
    private static final int LONG_WIDTH = 10;

    /** How far motion vectors of neighbors can point outside of the frame, in units of 1/4 pixels. It's a whole macroblock. */
    private static final int MARGIN = 16 << 2;
    /** Marks macroblocks with SPLIT_MV in {@link #aboveInfo}. */
    private static final int SPLIT = 4;

    private FrameHeader header;
    private BoolDecoder decoder;
    private byte[] probabilities;

    // Neighbors
    /** Reference frame of the macroblocks above, and {@link #SPLIT}. Everything outside of the frame counts as intra. */
    private byte[] aboveInfo = new byte[1];
    /** The motion vectors of the 4 lowest subblocks of the macroblocks above, 0 for intra macroblocks. The last one is also the one of the whole macroblock. */
    private int[] aboveMvs = new int[4];
    private int aboveLeftInfo;
    private int aboveLeftMv;
    private int leftInfo;
    /** The motion vectors of the 4 subblocks on the left. */
    private final int[] leftMvs = new int[4];

    // The range that motion vectors of neighbors get clamped to
    private int minRow;
    private int maxRow;
    private int minColumn;
    private int maxColumn;

    /** The three different motion vectors of the neighbors, starting at index 1, and how much weight they have. Index 0 stands for no motion. */
    private final int[] candidates = new int[4];
    private final int[] weights = new int[4];

    /** The motion vectors of all subblocks if the mode is SPLIT_MV, otherwise only the first one is valid. */
    final int[] mvs = new int[16];
    /** SPLIT_16 to SPLIT_TOP_BOTTOM, only valid if the mode is SPLIT_MV. */
    int split;

    void startFrame(@NotNull FrameHeader header, @NotNull BoolDecoder decoder, byte @NotNull [] probabilities) {
        this.header = header;
        this.decoder = decoder;
        this.probabilities = probabilities;
        if (this.aboveInfo.length < header.mbCols) {
            this.aboveInfo = new byte[header.mbCols];
            this.aboveMvs = new int[header.mbCols * 4];
        }
        Arrays.fill(this.aboveInfo, (byte) Vp8Constants.INTRA_FRAME);
        Arrays.fill(this.aboveMvs, 0);
    }

    void clearFrame() {
        this.header = null;
        this.decoder = null;
        this.probabilities = null;
    }

    void startRow(int mbRow) {
        this.leftInfo = Vp8Constants.INTRA_FRAME;
        this.aboveLeftInfo = Vp8Constants.INTRA_FRAME;
        Arrays.fill(this.leftMvs, 0);
        this.minRow = -(mbRow << 6) - MARGIN;
        this.maxRow = ((this.header.mbRows - 1 - mbRow) << 6) + MARGIN;
    }

    /**
     * Has to get called for every intra macroblock in an inter frame.
     */
    void addIntra(int mbCol) {
        this.finish(mbCol, Vp8Constants.INTRA_FRAME, 0);
    }

    /**
     * Parses the mode and the motion vectors of an inter macroblock.
     *
     * @return The mode, NEAREST_MV to SPLIT_MV.
     */
    int parse(int mbCol, int reference) {
        this.findCandidates(mbCol, reference);
        int[] weights = this.weights;
        BoolDecoder decoder = this.decoder;
        int mode;
        int mv = 0;
        if (!decoder.flag(modeProbability(weights[0], 0))) {
            mode = Vp8Constants.ZERO_MV;
        } else {
            this.minColumn = -(mbCol << 6) - MARGIN;
            this.maxColumn = ((this.header.mbCols - 1 - mbCol) << 6) + MARGIN;
            int splitWeight = this.sortCandidates(mbCol);
            if (!decoder.flag(modeProbability(weights[1], 1))) {
                mode = Vp8Constants.NEAREST_MV;
                mv = this.clamp(this.candidates[1]);
            } else if (!decoder.flag(modeProbability(weights[2], 2))) {
                mode = Vp8Constants.NEAR_MV;
                mv = this.clamp(this.candidates[2]);
            } else {
                // best_mv
                int best = (weights[1] >= weights[0]) ? this.clamp(this.candidates[1]) : 0;
                if (decoder.flag(modeProbability(splitWeight, 3))) {
                    this.parseSplit(mbCol, reference, best);
                    return Vp8Constants.SPLIT_MV;
                }
                mode = Vp8Constants.NEW_MV;
                mv = this.readMv(best);
            }
        }
        this.mvs[0] = mv;
        this.finish(mbCol, reference, mv);
        return mode;
    }

    private static int modeProbability(int weight, int node) {
        return Vp8Tables.MV_MODE_CONTEXTS[(weight << 2) | node] & 0xFF;
    }

    /**
     * Collects the motion vectors of the neighbors (vp8_find_near_mvs in section 16.3, up to the weights).
     */
    private void findCandidates(int mbCol, int reference) {
        int[] candidates = this.candidates;
        int[] weights = this.weights;
        boolean[] signBias = this.header.signBias;
        weights[0] = 0;
        weights[1] = 0;
        weights[2] = 0;
        weights[3] = 0;
        candidates[1] = 0;
        candidates[2] = 0;
        candidates[3] = 0;
        int last = 0;
        int aboveReference = this.aboveInfo[mbCol] & 3;
        if (aboveReference != Vp8Constants.INTRA_FRAME) {
            int mv = this.aboveMvs[(mbCol * 4) + 3];
            if (mv != 0) candidates[++last] = (signBias[aboveReference] != signBias[reference]) ? invert(mv) : mv;
            weights[last] += 2;
        }
        int leftReference = this.leftInfo & 3;
        if (leftReference != Vp8Constants.INTRA_FRAME) last = this.addCandidate(this.leftMvs[3], signBias[leftReference] != signBias[reference], last, 2);
        int aboveLeftReference = this.aboveLeftInfo & 3;
        if (aboveLeftReference != Vp8Constants.INTRA_FRAME) this.addCandidate(this.aboveLeftMv, signBias[aboveLeftReference] != signBias[reference], last, 1);
    }

    /**
     * @param last Index of the last candidate so far.
     * @return Index of the last candidate afterwards.
     */
    private int addCandidate(int mv, boolean invert, int last, int weight) {
        if (mv == 0) {
            this.weights[0] += weight;
            return last;
        }
        if (invert) mv = invert(mv);
        // Only the last one gets compared, so the same motion vector can be there twice
        if (mv != this.candidates[last]) this.candidates[++last] = mv;
        this.weights[last] += weight;
        return last;
    }

    private static int invert(int mv) {
        return MacroblockCommands.packMv(-MacroblockCommands.mvRow(mv), -MacroblockCommands.mvColumn(mv));
    }

    /**
     * Brings the candidates into their final order (the second part of vp8_find_near_mvs).
     *
     * @return The weight for the last node of the mode tree.
     */
    private int sortCandidates(int mbCol) {
        int[] candidates = this.candidates;
        int[] weights = this.weights;
        // With three candidates, the last one can be the same as the first one
        if ((weights[3] > 0) && (candidates[3] == candidates[1])) weights[1]++;
        if (weights[2] > weights[1]) {
            int weight = weights[1];
            weights[1] = weights[2];
            weights[2] = weight;
            int candidate = candidates[1];
            candidates[1] = candidates[2];
            candidates[2] = candidate;
        }
        return (((this.aboveInfo[mbCol] >> 2) + (this.leftInfo >> 2)) << 1) + (this.aboveLeftInfo >> 2);
    }

    private int clamp(int mv) {
        int row = Math.max(this.minRow, Math.min(this.maxRow, MacroblockCommands.mvRow(mv)));
        int column = Math.max(this.minColumn, Math.min(this.maxColumn, MacroblockCommands.mvColumn(mv)));
        return MacroblockCommands.packMv(row, column);
    }

    /**
     * Reads a motion vector that is stored as the difference to a prediction.
     */
    private int readMv(int prediction) {
        int row = this.readComponent(0);
        int column = this.readComponent(COMPONENT_PROBABILITIES);
        return MacroblockCommands.packMv(MacroblockCommands.mvRow(prediction) + row, MacroblockCommands.mvColumn(prediction) + column);
    }

    /**
     * read_mvcomponent (section 17.2).
     *
     * @param offset Index of the first probability of the component.
     */
    private int readComponent(int offset) {
        BoolDecoder decoder = this.decoder;
        byte[] probabilities = this.probabilities;
        int value;
        if (decoder.flag(probabilities[offset + IS_SHORT] & 0xFF)) {
            value = 0;
            for (int i = 0; i < 3; i++) value |= decoder.bit(probabilities[offset + LONG_BITS + i] & 0xFF) << i;
            for (int i = LONG_WIDTH - 1; i > 3; i--) value |= decoder.bit(probabilities[offset + LONG_BITS + i] & 0xFF) << i;
            // Without any higher bit, bit 3 has to be set, because the value would be a short one otherwise
            if ((value <= 15) || decoder.flag(probabilities[offset + LONG_BITS + 3] & 0xFF)) value |= 8;
        } else {
            value = decoder.tree(Vp8Tables.SHORT_MV_TREE, probabilities, offset + SHORT_TREE);
        }
        return ((value != 0) && decoder.flag(probabilities[offset + SIGN] & 0xFF)) ? -value : value;
    }

    /**
     * Parses the motion vectors of a macroblock with SPLIT_MV (section 16.4).
     */
    private void parseSplit(int mbCol, int reference, int best) {
        BoolDecoder decoder = this.decoder;
        int[] mvs = this.mvs;
        int[] leftMvs = this.leftMvs;
        int[] aboveMvs = this.aboveMvs;
        int aboveOffset = mbCol * 4;
        int split = decoder.tree(Vp8Tables.SPLIT_TREE, Vp8Tables.SPLIT_PROBABILITIES, 0);
        this.split = split;
        // Size of a part in subblocks
        int width = (split == Vp8Constants.SPLIT_16) ? 1 : (split == Vp8Constants.SPLIT_TOP_BOTTOM) ? 4 : 2;
        int height = (split == Vp8Constants.SPLIT_16) ? 1 : (split == Vp8Constants.SPLIT_LEFT_RIGHT) ? 4 : 2;
        for (int y = 0; y < 4; y += height) {
            for (int x = 0; x < 4; x += width) {
                int index = (y * 4) + x;
                int left = (x == 0) ? leftMvs[y] : mvs[index - 1];
                int above = (y == 0) ? aboveMvs[aboveOffset + x] : mvs[index - 4];
                int context = (left == above) ? ((above == 0) ? 4 : 3) : (above == 0) ? 2 : (left == 0) ? 1 : 0;
                int mv = switch (decoder.tree(Vp8Tables.SUBBLOCK_MV_TREE, Vp8Tables.SUBBLOCK_MV_PROBABILITIES, context * 3)) {
                    case Vp8Constants.LEFT_4X4 -> left;
                    case Vp8Constants.ABOVE_4X4 -> above;
                    case Vp8Constants.ZERO_4X4 -> 0;
                    default -> this.readMv(best);
                };
                for (int row = index; row < (index + (height * 4)); row += 4) {
                    for (int i = 0; i < width; i++) mvs[row + i] = mv;
                }
            }
        }
        this.aboveLeftInfo = this.aboveInfo[mbCol];
        this.aboveLeftMv = aboveMvs[aboveOffset + 3];
        this.aboveInfo[mbCol] = (byte) (reference | SPLIT);
        this.leftInfo = reference | SPLIT;
        for (int i = 0; i < 4; i++) {
            aboveMvs[aboveOffset + i] = mvs[12 + i];
            leftMvs[i] = mvs[(i * 4) + 3];
        }
    }

    /**
     * Makes a macroblock with a single motion vector a neighbor of the next ones.
     */
    private void finish(int mbCol, int reference, int mv) {
        int[] aboveMvs = this.aboveMvs;
        int[] leftMvs = this.leftMvs;
        int offset = mbCol * 4;
        this.aboveLeftInfo = this.aboveInfo[mbCol];
        this.aboveLeftMv = aboveMvs[offset + 3];
        this.aboveInfo[mbCol] = (byte) reference;
        this.leftInfo = reference;
        aboveMvs[offset] = mv;
        aboveMvs[offset + 1] = mv;
        aboveMvs[offset + 2] = mv;
        aboveMvs[offset + 3] = mv;
        leftMvs[0] = mv;
        leftMvs[1] = mv;
        leftMvs[2] = mv;
        leftMvs[3] = mv;
    }

}
