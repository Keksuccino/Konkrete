package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * CDEF, the constrained directional enhancement filter (section 7.15 of the specification). It removes the noise that the compression leaves around sharp edges, by mixing
 * every pixel with its neighbors. It uses the ones along the edge and not the ones across it, so the edge stays sharp. One object per thread, because it has scratch
 * memory.<br><br>
 *
 * These are the terms that all CDEF classes use:
 * <ul>
 *     <li><b>Direction:</b> the one of 8 directions that the edges in a block run along. {@link CdefKernels#findDirections} finds it for every block of 8x8 luma pixels, and the chroma
 *     blocks use the one of their luma block.</li>
 *     <li><b>Taps:</b> the neighbors that a pixel gets mixed with. The primary taps are 1 and 2 pixels away in the direction of the block, on both sides. The secondary
 *     taps are the same in the two directions that are 45 degrees next to it.</li>
 *     <li><b>Strength:</b> how much the taps can change a pixel, 0 to 15 for the primary and 0, 1, 2 or 4 for the secondary ones. With 0, they don't get used. A frame has
 *     up to 8 sets of strengths, and every block of 64x64 luma pixels uses one of them (cdef_idx), see {@link CdefInfo}.</li>
 *     <li><b>Damping:</b> how fast a tap loses its effect when it differs more from the pixel, 3 to 6 for luma and 1 less for chroma. A tap that differs a lot is probably
 *     on the other side of an edge, so it has to be ignored. {@link CdefTaps} has the formula (constrain).</li>
 * </ul>
 * Blocks without coefficients (skip) don't get filtered at all.<br><br>
 *
 * This class finds the blocks and their strengths, and the {@link CdefKernels} calculate with their pixels. The object is only for frames with one bit depth.
 */
public final class CdefFilter {

    // A block of the stripe as an int: column | row << 16 | cdef_idx << 19, in units of 8x8 luma pixels. CdefKernels.findDirections knows this format too
    private static final int COLUMN_MASK = 0xFFFF;
    private static final int ROW_SHIFT = 16;
    private static final int INDEX_SHIFT = 19;

    /** Cdef_Uv_Dir for 4:2:2 video. Its chroma pixels are twice as wide as high, so edges have another direction there. In all other formats that CDEF gets, the direction is the same. */
    private static final int[] DIRECTIONS_422 = {7, 0, 2, 4, 5, 6, 6, 6};

    /** What the strengths of the frame header get shifted by, and what the damping gets on top (coeffShift). */
    private final int strengthShift;
    private final CdefKernels luma;
    /** NULL before the first video with colors. */
    @Nullable
    private CdefKernels chroma;
    /** The format that {@link #chroma} is for. */
    @Nullable
    private PixelFormat format;

    private int[] blocks = new int[0];
    private int blockCount;

    // First and last (exclusive) row of 8x8 luma blocks of the stripe
    private int startRow;
    private int endRow;
    // For every column of 64x64 blocks if any of its blocks in the stripe need the pixels of luma or chroma
    private boolean[] lumaColumns = new boolean[0];
    private boolean[] chromaColumns = new boolean[0];
    private boolean needsLuma;
    private boolean needsChroma;

    // The blocks that need their direction, and the results of CdefKernels.findDirections
    private int[] directionBlocks = new int[0];
    private int directionCount;
    private int[] directions = new int[0];

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for.
     */
    public CdefFilter(int bitDepth) {
        this.strengthShift = bitDepth - 8;
        this.luma = CdefKernels.createLuma(bitDepth);
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.luma.clearFrame();
        if (this.chroma != null) this.chroma.clearFrame();
    }

    /**
     * Filters one stripe in place. The horizontal edges up to the end of the stripe have to be deblocked and {@link StripeBoundaries} has to have the rows around it.
     */
    public void filterStripe(@NotNull DecodingFrame frame, int stripe) {
        if (!frame.cdef.isUsed()) return;
        this.startRow = Math.max(0, (stripe * 8) - 1);
        this.endRow = Math.min(frame.header.miRows >> 1, (stripe * 8) + 7);
        this.findBlocks(frame);
        if (this.blockCount == 0) return;
        FrameHeader header = frame.header;
        if (this.needsLuma) this.luma.start(frame, stripe, this.startRow, this.endRow, this.lumaColumns, header.cdefDamping + this.strengthShift);
        if (this.needsChroma) {
            PixelFormat format = frame.picture.format;
            if (!format.equals(this.format)) {
                this.chroma = CdefKernels.createChroma(format);
                this.format = format;
            }
            this.chroma.start(frame, stripe, this.startRow, this.endRow, this.chromaColumns, header.cdefDamping + this.strengthShift - 1);
        }
        if (this.directionCount != 0) this.luma.findDirections(this.directionBlocks, this.directionCount, this.directions);
        int nextDirection = 0;
        for (int start = 0; start < this.blockCount;) {
            int row = (this.blocks[start] >> ROW_SHIFT) & 7;
            int end = start + 1;
            while ((end < this.blockCount) && (((this.blocks[end] >> ROW_SHIFT) & 7) == row)) {
                end++;
            }
            nextDirection = this.filterRow(header, row, start, end, nextDirection);
            start = end;
        }
        if (this.needsLuma) this.luma.finish();
        if (this.needsChroma) this.chroma.finish();
    }

    /** Fills the lists with all blocks of the stripe that have coefficients and any strength above 0, row by row, and with the ones of them that have a primary strength, so they need a direction. */
    private void findBlocks(@NotNull DecodingFrame frame) {
        FrameHeader header = frame.header;
        int columns = header.miCols >> 1;
        if (this.blocks.length < (columns * 8)) {
            this.blocks = new int[columns * 8];
            this.directionBlocks = new int[columns * 8];
            this.directions = new int[columns * 8];
        }
        int columns64 = (columns + 7) >> 3;
        if (this.lumaColumns.length < columns64) {
            this.lumaColumns = new boolean[columns64];
            this.chromaColumns = new boolean[columns64];
        }
        Arrays.fill(this.lumaColumns, 0, columns64, false);
        Arrays.fill(this.chromaColumns, 0, columns64, false);
        this.needsLuma = false;
        this.needsChroma = false;
        int count = 0;
        int directionCount = 0;
        for (int row = this.startRow; row < this.endRow; row++) {
            for (int column64 = 0; column64 < columns64; column64++) {
                int coded = (int) (frame.cdef.getCoded(row >> 3, column64) >>> ((row & 7) * 8)) & 255;
                if (coded == 0) continue;
                int index = frame.cdef.getIndex(row >> 3, column64);
                if (index < 0) continue;
                // The direction of chroma blocks is the one of the luma blocks
                boolean direction = (header.cdefYPriStrength[index] | header.cdefUvPriStrength[index]) != 0;
                boolean luma = direction || (header.cdefYSecStrength[index] != 0);
                boolean chroma = (header.cdefUvPriStrength[index] | header.cdefUvSecStrength[index]) != 0;
                if (!luma && !chroma) continue;
                this.lumaColumns[column64] |= luma;
                this.chromaColumns[column64] |= chroma;
                this.needsLuma |= luma;
                this.needsChroma |= chroma;
                int block = (column64 * 8) | ((row - this.startRow) << ROW_SHIFT) | (index << INDEX_SHIFT);
                int first = count;
                for (; coded != 0; coded &= coded - 1) {
                    this.blocks[count++] = block + Integer.numberOfTrailingZeros(coded);
                }
                if (direction) {
                    for (int i = first; i < count; i++) {
                        this.directionBlocks[directionCount++] = this.blocks[i];
                    }
                }
            }
        }
        this.blockCount = count;
        this.directionCount = directionCount;
    }

    /**
     * Filters the blocks of a row of blocks.
     *
     * @param nextDirection Index of the next entry of {@link #directions}. The return value is the one for the row after this one.
     */
    private int filterRow(@NotNull FrameHeader header, int row, int start, int end, int nextDirection) {
        if (this.needsLuma) this.luma.startRow(row);
        if (this.needsChroma) this.chroma.startRow(row);
        boolean is422 = this.needsChroma && (this.format.chromaShiftX() != 0) && (this.format.chromaShiftY() == 0);
        int lastIndex = -1;
        int lumaStrength = 0;
        int lumaSecondary = 0;
        int chromaStrength = 0;
        int chromaSecondary = 0;
        for (int i = start; i < end; i++) {
            int column = this.blocks[i] & COLUMN_MASK;
            int index = this.blocks[i] >> INDEX_SHIFT;
            if (index != lastIndex) {
                lumaStrength = header.cdefYPriStrength[index] << this.strengthShift;
                lumaSecondary = header.cdefYSecStrength[index] << this.strengthShift;
                chromaStrength = header.cdefUvPriStrength[index] << this.strengthShift;
                chromaSecondary = header.cdefUvSecStrength[index] << this.strengthShift;
                lastIndex = index;
            }
            int found = ((lumaStrength | chromaStrength) != 0) ? this.directions[nextDirection++] : 0;
            int direction = found & 7;
            // Without a primary strength in the header, the direction is 0, no matter what the other plane needs
            if (lumaStrength != 0) {
                int adjusted = adjustStrength(lumaStrength, found >>> 3);
                if ((adjusted | lumaSecondary) != 0) this.luma.filter(column, direction, adjusted, lumaSecondary);
            } else if (lumaSecondary != 0) {
                this.luma.filterSecondary(column, lumaSecondary);
            }
            if (chromaStrength != 0) {
                this.chroma.filter(column, is422 ? DIRECTIONS_422[direction] : direction, chromaStrength, chromaSecondary);
            } else if (chromaSecondary != 0) {
                this.chroma.filterSecondary(column, chromaSecondary);
            }
        }
        if (this.needsLuma) this.luma.finishRow();
        if (this.needsChroma) this.chroma.finishRow();
        return nextDirection;
    }

    /**
     * Lowers the primary strength of luma blocks without a clear direction (steps 4 and 5 of the CDEF block process, section 7.15.1).
     *
     * @param variance How clear the direction is, see {@link CdefKernels#findDirections}. With 0, the block has no primary strength anymore.
     */
    private static int adjustStrength(int strength, int variance) {
        if (variance == 0) return 0;
        int varianceStrength = ((variance >> 6) != 0) ? Math.min(31 - Integer.numberOfLeadingZeros(variance >> 6), 12) : 0;
        return ((strength * (4 + varianceStrength)) + 8) >> 4;
    }

}
