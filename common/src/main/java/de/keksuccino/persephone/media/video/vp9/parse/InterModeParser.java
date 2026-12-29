package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.entropy.Probabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolCounts;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolTrees;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.header.CompressedHeader;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the reference frames, modes and motion vectors of inter blocks (inter_block_mode_info and everything below it, in section 6.4 of the specification).
 */
final class InterModeParser {

    /** Motion vectors have to be smaller than this in both directions. */
    private static final int MV_LIMIT = 1 << 14;
    /** COMPANDED_MVREF_THRESH in units of 1/8 pixels: only motion vectors that are predicted to be shorter than that can have the highest precision. */
    private static final int MAX_PRECISE_MV = 8 << 3;

    private final BoolDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;
    private final MvPredictor predictor;
    private final int[] counts;

    private FrameHeader header;
    private CompressedHeader compressedHeader;
    private byte[] probabilities;
    private boolean fixedRefSignBias;
    private byte[] compModeContexts;
    private byte[] compRefContexts;
    /** The motion vector predictions for NEWMV (BestMv), for both reference frames. */
    private final int[] bestMvs = new int[2];

    InterModeParser(@NotNull BoolDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts, @NotNull SymbolCounts counts) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
        this.predictor = new MvPredictor(contexts);
        this.counts = counts.values;
    }

    void startTile(@NotNull DecodingFrame frame, int miColStart, int miColEnd) {
        this.header = frame.header;
        this.compressedHeader = frame.compressedHeader;
        this.probabilities = frame.probabilities.values;
        this.fixedRefSignBias = this.header.refFrameSignBias[this.compressedHeader.compFixedRef];
        this.compModeContexts = ReferenceContexts.compMode(this.compressedHeader, this.fixedRefSignBias);
        this.compRefContexts = ReferenceContexts.compRef(this.compressedHeader, this.fixedRefSignBias);
        this.predictor.startTile(frame, miColStart, miColEnd);
    }

    void clearFrame() {
        this.header = null;
        this.predictor.clearFrame();
    }

    /** Reads everything about the current block that only inter blocks have (inter_block_mode_info). */
    void read() {
        Block block = this.block;
        this.readRefFrames();
        boolean small = block.isSmall();
        int modeContext = this.predictor.modeContext(block);
        if (this.header.isFeatureActive(block.segmentId, Vp9Constants.SEG_LVL_SKIP)) {
            block.interMode = Vp9Constants.ZEROMV;
            if (small) throw new IllegalStateException("VP9 block is too small for its segment");
        } else if (!small) {
            block.interMode = this.readInterMode(modeContext);
        }
        block.interpFilter = this.readInterpFilter();
        if (small) {
            this.readSmallBlock(modeContext);
        } else {
            this.assignMv(MvPredictor.WHOLE_BLOCK);
        }
    }

    /** Reads the one or two reference frames of the block (ref_frames). */
    private void readRefFrames() {
        Block block = this.block;
        block.refFrame1 = 0;
        if (this.header.isFeatureActive(block.segmentId, Vp9Constants.SEG_LVL_REF_FRAME)) {
            block.refFrame0 = this.header.getFeatureData(block.segmentId, Vp9Constants.SEG_LVL_REF_FRAME);
            return;
        }
        int neighbors = this.contexts.referenceIndex();
        int referenceMode = this.compressedHeader.referenceMode;
        boolean compound = referenceMode == Vp9Constants.COMPOUND_REFERENCE;
        if (referenceMode == Vp9Constants.REFERENCE_MODE_SELECT) compound = this.readBit(Probabilities.COMP_MODE, SymbolCounts.COMP_MODE, this.compModeContexts[neighbors]) != 0;
        if (compound) {
            int compRef = this.readBit(Probabilities.COMP_REF, SymbolCounts.COMP_REF, this.compRefContexts[neighbors]);
            int variable = (compRef != 0) ? this.compressedHeader.compVarRef1 : this.compressedHeader.compVarRef0;
            block.refFrame0 = this.fixedRefSignBias ? variable : this.compressedHeader.compFixedRef;
            block.refFrame1 = this.fixedRefSignBias ? this.compressedHeader.compFixedRef : variable;
        } else if (this.readBit(Probabilities.SINGLE_REF, SymbolCounts.SINGLE_REF, ReferenceContexts.SINGLE_REF_P1[neighbors] * 2) == 0) {
            block.refFrame0 = Vp9Constants.LAST_FRAME;
        } else {
            block.refFrame0 = Vp9Constants.GOLDEN_FRAME + this.readBit(Probabilities.SINGLE_REF, SymbolCounts.SINGLE_REF, (ReferenceContexts.SINGLE_REF_P2[neighbors] * 2) + 1);
        }
    }

    private int readBit(int probability, int count, int context) {
        int bit = this.decoder.bit(this.probabilities[probability + context] & 0xFF);
        this.counts[count + (context * 2) + bit]++;
        return bit;
    }

    /** Reads where the motion vector of the block or part comes from (inter_mode), {@link Vp9Constants#NEARESTMV} to {@link Vp9Constants#NEWMV}. */
    private int readInterMode(int context) {
        int symbol = this.decoder.tree(SymbolTrees.INTER_MODE, this.probabilities, Probabilities.INTER_MODE + (context * 3));
        this.counts[SymbolCounts.INTER_MODE + (context * 4) + symbol]++;
        return Vp9Constants.NEARESTMV + symbol;
    }

    /** Reads the filter for motion vectors that point between pixels (interp_filter), or takes the one of the frame. */
    private int readInterpFilter() {
        if (this.header.interpFilter != Vp9Constants.SWITCHABLE) return this.header.interpFilter;
        int context = this.contexts.interpFilterContext();
        int filter = this.decoder.tree(SymbolTrees.INTERP_FILTER, this.probabilities, Probabilities.INTERP_FILTER + (context * 2));
        this.counts[SymbolCounts.INTERP_FILTER + (context * 3) + filter]++;
        return filter;
    }

    /**
     * The parts of a block smaller than 8x8. Every one has its own mode.
     */
    private void readSmallBlock(int modeContext) {
        Block block = this.block;
        int width = Vp9Tables.BLOCK_WIDTH_4[block.size];
        int height = Vp9Tables.BLOCK_HEIGHT_4[block.size];
        for (int y = 0; y < 2; y += height) {
            for (int x = 0; x < 2; x += width) {
                int part = (y * 2) + x;
                block.interMode = this.readInterMode(modeContext);
                this.assignMv(part);
                if (width == 2) this.copyPart(part, part + 1);
                if (height == 2) this.copyPart(part, part + 2);
            }
        }
    }

    private void copyPart(int from, int to) {
        int[] mvs = this.block.mvs;
        mvs[to * 2] = mvs[from * 2];
        mvs[(to * 2) + 1] = mvs[(from * 2) + 1];
    }

    /**
     * Finds the motion vectors for the mode, and stores them in the block (assign_mv).
     *
     * @param part The part of a block smaller than 8x8, or {@link MvPredictor#WHOLE_BLOCK}.
     */
    private void assignMv(int part) {
        Block block = this.block;
        int references = block.isCompound() ? 2 : 1;
        // Larger blocks have their motion vectors in the last part
        int target = ((part == MvPredictor.WHOLE_BLOCK) ? 3 : part) * 2;
        block.mvs[target + 1] = 0;
        switch (block.interMode) {
            case Vp9Constants.ZEROMV -> block.mvs[target] = 0;
            case Vp9Constants.NEWMV -> {
                // Parts of a block use the prediction for the whole block here. Both predictions have to be there before anything gets read, but they don't depend on what gets read
                for (int i = 0; i < references; i++) {
                    this.predictor.find(block, (i == 0) ? block.refFrame0 : block.refFrame1, MvPredictor.WHOLE_BLOCK, true);
                    this.bestMvs[i] = this.lowerPrecision(this.predictor.nearestMv);
                }
                for (int i = 0; i < references; i++) {
                    block.mvs[target + i] = this.readMv(this.bestMvs[i]);
                }
            }
            default -> {
                boolean nearest = block.interMode == Vp9Constants.NEARESTMV;
                for (int i = 0; i < references; i++) {
                    int refFrame = (i == 0) ? block.refFrame0 : block.refFrame1;
                    if (part == MvPredictor.WHOLE_BLOCK) {
                        this.predictor.find(block, refFrame, part, nearest);
                        block.mvs[target + i] = this.lowerPrecision(nearest ? this.predictor.nearestMv : this.predictor.nearMv);
                    } else {
                        block.mvs[target + i] = this.predictPart(refFrame, i, part, nearest);
                    }
                }
            }
        }
    }

    /**
     * Finds the motion vector for NEARESTMV or NEARMV of a part of a small block (append_sub8x8_mvs). The parts before it are candidates too. Unlike the prediction for whole blocks, it keeps the full
     * precision.
     */
    private int predictPart(int refFrame, int reference, int part, boolean nearest) {
        int[] mvs = this.block.mvs;
        if (part == 0) {
            this.predictor.find(this.block, refFrame, part, nearest);
            return nearest ? this.predictor.nearestMv : this.predictor.nearMv;
        }
        int nearestMv = mvs[((part == 3) ? (2 * 2) : 0) + reference];
        if (nearest) return nearestMv;
        // The first candidate that is different from the nearest motion vector
        if (part == 3) {
            if (mvs[2 + reference] != nearestMv) return mvs[2 + reference];
            if (mvs[reference] != nearestMv) return mvs[reference];
        }
        this.predictor.find(this.block, refFrame, part, false);
        if (this.predictor.nearestMv != nearestMv) return this.predictor.nearestMv;
        return (this.predictor.nearMv != nearestMv) ? this.predictor.nearMv : 0;
    }

    /**
     * Rounds a predicted motion vector towards 0 to 1/4 pixels, unless it can have 1/8 pixels (lower_mv_precision). The specification clamps it once more afterwards, but that never changes it,
     * because it's already inside of stricter limits.
     */
    private int lowerPrecision(int mv) {
        if (this.usesHighPrecision(mv)) return mv;
        int row = BlockCommands.mvRow(mv);
        int column = BlockCommands.mvColumn(mv);
        if ((row & 1) != 0) row += (row > 0) ? -1 : 1;
        if ((column & 1) != 0) column += (column > 0) ? -1 : 1;
        return BlockCommands.packMv(row, column);
    }

    /** If a motion vector can have 1/8 pixels (use_mv_hp). The frame has to allow it, and the predicted motion vector has to be shorter than 8 pixels in both directions. */
    private boolean usesHighPrecision(int mv) {
        return this.header.allowHighPrecisionMv && (Math.abs(BlockCommands.mvRow(mv)) < MAX_PRECISE_MV) && (Math.abs(BlockCommands.mvColumn(mv)) < MAX_PRECISE_MV);
    }

    /**
     * Reads the difference to a prediction (read_mv).
     *
     * @return The complete motion vector, so the prediction with the difference.
     * @throws IllegalStateException If it's too long, which only happens with broken data.
     */
    private int readMv(int prediction) {
        boolean highPrecision = this.usesHighPrecision(prediction);
        int joint = this.decoder.tree(SymbolTrees.MV_JOINT, this.probabilities, Probabilities.MV_JOINT);
        this.counts[SymbolCounts.MV_JOINT + joint]++;
        int row = BlockCommands.mvRow(prediction);
        int column = BlockCommands.mvColumn(prediction);
        if ((joint & 2) != 0) row += this.readMvComponent(0, highPrecision);
        if ((joint & 1) != 0) column += this.readMvComponent(1, highPrecision);
        if ((Math.abs(row) >= MV_LIMIT) || (Math.abs(column) >= MV_LIMIT)) throw new IllegalStateException("VP9 motion vector is too long");
        return BlockCommands.packMv(row, column);
    }

    /**
     * Reads the difference to the prediction in one direction (read_mv_component). {@link Probabilities#MV_COMPONENTS} explains how it's stored.
     *
     * @param component 0 for the row, 1 for the column.
     * @return The difference in 1/8 pixels, never 0.
     */
    private int readMvComponent(int component, boolean highPrecision) {
        BoolDecoder decoder = this.decoder;
        byte[] probabilities = this.probabilities;
        int[] counts = this.counts;
        int probability = Probabilities.MV_COMPONENTS + (component * Probabilities.MV_COMPONENT_SIZE);
        int count = SymbolCounts.MV_COMPONENTS + (component * SymbolCounts.MV_COMPONENT_SIZE);
        int sign = decoder.bit(probabilities[probability + Probabilities.MV_SIGN] & 0xFF);
        counts[count + SymbolCounts.MV_SIGN + sign]++;
        int mvClass = decoder.tree(SymbolTrees.MV_CLASS, probabilities, probability + Probabilities.MV_CLASS);
        counts[count + SymbolCounts.MV_CLASS + mvClass]++;
        int integer = 0;
        int fractionProbability = probability + Probabilities.MV_FR;
        int fractionCount = count + SymbolCounts.MV_FR;
        int hpProbability = probability + Probabilities.MV_HP;
        int hpCount = count + SymbolCounts.MV_HP;
        if (mvClass == 0) {
            integer = decoder.bit(probabilities[probability + Probabilities.MV_CLASS0_BIT] & 0xFF);
            counts[count + SymbolCounts.MV_CLASS0_BIT + integer]++;
            fractionProbability = probability + Probabilities.MV_CLASS0_FR + (integer * 3);
            fractionCount = count + SymbolCounts.MV_CLASS0_FR + (integer * 4);
            hpProbability = probability + Probabilities.MV_CLASS0_HP;
            hpCount = count + SymbolCounts.MV_CLASS0_HP;
        } else {
            for (int i = 0; i < mvClass; i++) {
                int bit = decoder.bit(probabilities[probability + Probabilities.MV_BITS + i] & 0xFF);
                counts[count + SymbolCounts.MV_BITS + (i * 2) + bit]++;
                integer |= bit << i;
            }
        }
        int fraction = decoder.tree(SymbolTrees.MV_FR, probabilities, fractionProbability);
        counts[fractionCount + fraction]++;
        // The bit counts as 1 if it isn't there, also for the adaptation of its probability
        int hp = highPrecision ? decoder.bit(probabilities[hpProbability] & 0xFF) : 1;
        counts[hpCount + hp]++;
        int magnitude = ((integer << 3) | (fraction << 1) | hp) + 1;
        if (mvClass > 0) magnitude += 2 << (mvClass + 2);
        return (sign != 0) ? -magnitude : magnitude;
    }

}
