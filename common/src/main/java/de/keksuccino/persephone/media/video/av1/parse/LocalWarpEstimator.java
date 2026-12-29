package de.keksuccino.persephone.media.video.av1.parse;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.recon.WarpModel;
import org.jetbrains.annotations.NotNull;

/**
 * Calculates the local warp of a block. That's a prediction that can also turn and stretch the pixels, not only move them. The warp isn't in the bitstream, the decoder
 * estimates it from the motion vectors of the neighbor blocks. One object per tile parser.<br>
 * Two calls are needed per block, both after {@link Block#mv0} is known: {@link #findSamples} collects the neighbors (section 7.10.4 of the specification), and
 * {@link #estimate} calculates the warp from them (section 7.11.3.8).
 */
final class LocalWarpEstimator {

    /** The most neighbors that can be used (LEAST_SQUARES_SAMPLES_MAX). */
    private static final int MAX_SAMPLES = 8;
    /** Neighbors don't count if the row or the column of their motion vector differs this much from the one of the block, in units of 1/8 pixels (LS_MV_MAX). */
    private static final int MAX_MV_DIFFERENCE = 256;
    /** The value 1 of a warp parameter. */
    private static final int ONE = 1 << Av1Constants.WARPEDMODEL_PREC_BITS;
    /** How far the four values of the matrix can be away from the ones without a warp (WARPEDMODEL_NONDIAGAFFINE_CLAMP). */
    private static final int MATRIX_LIMIT = 1 << 13;
    /** How large the translation of a warp can be (WARPEDMODEL_TRANS_CLAMP). */
    private static final int TRANSLATION_LIMIT = 1 << 23;

    /** How many usable neighbors {@link #findSamples} found, 0 to 8 (NumSamples). With 0, the block can't have a local warp. */
    int numSamples;
    /** If the last {@link #estimate} call found a usable warp (LocalValid, including the check of the shear parameters). */
    boolean valid;

    /** Only checks the shear parameters. */
    private final WarpModel model = new WarpModel();
    private int numSamplesScanned;
    /** CandList: the center of every neighbor block and its motion vector, 3 values per sample: y, x and packed motion vector. Positions are in units of 1/8 pixels. */
    private final int[] samples = new int[MAX_SAMPLES * 3];
    private int[] cells;
    private long[] mvs;
    private int firstRecord;
    private int stride;
    private int miRows;
    private int miCols;
    // The values of the block that gets processed
    private int references;
    private int blockMv;
    private int threshold;

    void startTile(@NotNull DecodingFrame frame, int firstRecord) {
        this.cells = frame.modeInfo.cells;
        this.mvs = frame.modeInfo.mvs;
        this.stride = frame.modeInfo.stride;
        this.firstRecord = firstRecord;
        this.miRows = frame.header.miRows;
        this.miCols = frame.header.miCols;
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    void clearFrame() {
        this.cells = null;
        this.mvs = null;
    }

    /**
     * Collects the neighbor blocks that a local warp can be estimated from (the find warp samples process, section 7.10.4). These are the ones that only use the same
     * reference frame and have a similar motion vector. If no motion vector is similar, the first neighbor with the same reference frame counts anyway. Sets
     * {@link #numSamples}.
     *
     * @param position Index of the first cell of the block.
     * @param rowAbove Index of the cell above it.
     * @param aboveRight If the cell above the first column on the right side of the block is decoded already.
     */
    void findSamples(@NotNull Block block, int position, int rowAbove, boolean aboveRight) {
        int[] cells = this.cells;
        int miRow = block.miRow;
        int miCol = block.miCol;
        int width4 = block.width4;
        int height4 = block.height4;
        this.numSamples = 0;
        this.numSamplesScanned = 0;
        this.references = 1 << (ModeInfoMap.CELL_REFERENCES_SHIFT + block.refFrame0);
        this.blockMv = block.mv0;
        this.threshold = Math.max(16, Math.min(112, Math.max(width4, height4) * 4));
        boolean topLeft = true;
        boolean topRight = true;
        if (block.availU) {
            int cell = cells[rowAbove];
            int candidateWidth = 1 << ((cell >>> ModeInfoMap.CELL_WIDTH_SHIFT) & 7);
            if (width4 <= candidateWidth) {
                int offset = miCol & (candidateWidth - 1);
                if (offset > 0) topLeft = false;
                if ((candidateWidth - offset) > width4) topRight = false;
                this.addSample(cell, miRow - 1, miCol);
            } else {
                int end = Math.min(width4, this.miCols - miCol);
                for (int i = 0; i < end; i += 1 << ((cell >>> ModeInfoMap.CELL_WIDTH_SHIFT) & 7)) {
                    cell = cells[rowAbove + i];
                    this.addSample(cell, miRow - 1, miCol + i);
                }
            }
        }
        if (block.availL) {
            int cell = cells[position - 1];
            int candidateHeight = 1 << ((cell >>> ModeInfoMap.CELL_HEIGHT_SHIFT) & 7);
            if (height4 <= candidateHeight) {
                if ((miRow & (candidateHeight - 1)) != 0) topLeft = false;
                this.addSample(cell, miRow, miCol - 1);
            } else {
                int end = Math.min(height4, this.miRows - miRow);
                for (int i = 0; i < end; i += 1 << ((cell >>> ModeInfoMap.CELL_HEIGHT_SHIFT) & 7)) {
                    cell = cells[position - 1 + (i * this.stride)];
                    this.addSample(cell, miRow + i, miCol - 1);
                }
            }
        }
        if (topLeft && block.availU && block.availL) this.addSample(cells[rowAbove - 1], miRow - 1, miCol - 1);
        if (topRight && aboveRight) this.addSample(cells[rowAbove + width4], miRow - 1, miCol + width4);
        if ((this.numSamples == 0) && (this.numSamplesScanned > 0)) this.numSamples = 1;
    }

    /**
     * Adds a neighbor block if it can be used (the add sample process, section 7.10.4.2).
     */
    private void addSample(int cell, int miRow, int miCol) {
        // Only blocks with the same reference frame and nothing else, so no compound and no inter-intra blocks
        if (((cell & ModeInfoMap.CELL_REFERENCES_MASK) != this.references) || (this.numSamplesScanned >= MAX_SAMPLES)) return;
        int mv = (int) this.mvs[this.firstRecord + (cell & ModeInfoMap.CELL_RECORD_MASK)];
        int difference = Math.abs((mv >> 16) - (this.blockMv >> 16)) + Math.abs((short) mv - (short) this.blockMv);
        boolean valid = difference <= this.threshold;
        this.numSamplesScanned++;
        if (!valid && (this.numSamplesScanned > 1)) return;
        int width4 = 1 << ((cell >>> ModeInfoMap.CELL_WIDTH_SHIFT) & 7);
        int height4 = 1 << ((cell >>> ModeInfoMap.CELL_HEIGHT_SHIFT) & 7);
        int index = this.numSamples * 3;
        this.samples[index] = center(miRow & -height4, height4);
        this.samples[index + 1] = center(miCol & -width4, width4);
        this.samples[index + 2] = mv;
        if (valid) this.numSamples++;
    }

    /**
     * The center of a block in one direction, in units of 1/8 pixels.
     */
    private static int center(int position4, int size4) {
        return ((position4 * 4) + (size4 * 2) - 1) * 8;
    }

    /**
     * Calculates the warp from the neighbors that {@link #findSamples} found for the same block, with a least squares fit (the warp estimation process, section 7.11.3.8).
     * Sets {@link #valid}.
     *
     * @param params Gets the result (LocalWarpParams): 6 values in the format that {@link de.keksuccino.persephone.media.video.av1.header.FrameHeader#gmParams} has for
     *     AFFINE. If there is no usable warp, they mean nothing, and the block gets predicted without one.
     */
    void estimate(@NotNull Block block, int @NotNull [] params) {
        int centerY = center(block.miRow, block.height4);
        int centerX = center(block.miCol, block.width4);
        int mvRow = block.mv0 >> 16;
        int mvColumn = (short) block.mv0;
        long a00 = 0;
        long a01 = 0;
        long a11 = 0;
        long bx0 = 0;
        long bx1 = 0;
        long by0 = 0;
        long by1 = 0;
        for (int i = 0; i < this.numSamples; i++) {
            int mv = this.samples[(i * 3) + 2];
            int sy = this.samples[i * 3] - centerY;
            int sx = this.samples[(i * 3) + 1] - centerX;
            int dy = sy + (mv >> 16) - mvRow;
            int dx = sx + (short) mv - mvColumn;
            if ((Math.abs(sx - dx) >= MAX_MV_DIFFERENCE) || (Math.abs(sy - dy) >= MAX_MV_DIFFERENCE)) continue;
            a00 += product(sx, sx) + 8;
            a01 += product(sx, sy) + 4;
            a11 += product(sy, sy) + 8;
            bx0 += product(sx, dx) + 8;
            bx1 += product(sy, dx) + 4;
            by0 += product(sx, dy) + 4;
            by1 += product(sy, dy) + 8;
        }
        long determinant = (a00 * a11) - (a01 * a01);
        this.valid = determinant != 0;
        if (!this.valid) return;
        // The divisor has to be above 512. The determinant is at least 1968: if x and y are the distance between the centers of a sample and the block in 1/4 pixels, the sample adds
        // (x + 2)^2 + 4, (y + 2)^2 + 4 and (x + 2) * (y + 2) to the matrix, and one of the distances is always at least 24.
        int shift = WarpModel.divisorShift(determinant) - Av1Constants.WARPEDMODEL_PREC_BITS;
        long factor = WarpModel.divisorFactor(determinant);
        params[2] = ONE + divide((a11 * bx0) - (a01 * bx1), factor, shift, ONE);
        params[3] = divide((a00 * bx1) - (a01 * bx0), factor, shift, 0);
        params[4] = divide((a11 * by0) - (a01 * by1), factor, shift, 0);
        params[5] = ONE + divide((a00 * by1) - (a01 * by0), factor, shift, ONE);
        // The warp has to move the center of the block by its motion vector
        int middleY = centerY >> 3;
        int middleX = centerX >> 3;
        long vx = ((long) mvColumn << (Av1Constants.WARPEDMODEL_PREC_BITS - 3)) - (((long) middleX * (params[2] - ONE)) + ((long) middleY * params[3]));
        long vy = ((long) mvRow << (Av1Constants.WARPEDMODEL_PREC_BITS - 3)) - (((long) middleX * params[4]) + ((long) middleY * (params[5] - ONE)));
        params[0] = clamp(vx, -TRANSLATION_LIMIT, TRANSLATION_LIMIT - 1);
        params[1] = clamp(vy, -TRANSLATION_LIMIT, TRANSLATION_LIMIT - 1);
        this.valid = this.model.set(params, 0);
    }

    /** What a pair of distances adds to the sums of the least squares fit (ls_product). */
    private static int product(int a, int b) {
        return ((a * b) >> 2) + (a + b);
    }

    /** The functions diag and nondiag, relative to the value that the parameter has without a warp. */
    private static int divide(long value, long factor, int shift, int identity) {
        return clamp(MvMath.round2Signed(value * factor, shift) - identity, -MATRIX_LIMIT + 1, MATRIX_LIMIT - 1);
    }

    private static int clamp(long value, int min, int max) {
        return (int) Math.max(min, Math.min(max, value));
    }

}
