package de.keksuccino.persephone.media.video.vp9.filter;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import org.jetbrains.annotations.NotNull;

/**
 * The loop filter (section 8.8 of the specification): smooths the pixels on both sides of the edges between blocks. Without it, the edges would be visible, because every block gets predicted and
 * transformed on its own. Later frames use the filtered pixels as reference, so only frames that no other frame uses can go without the filter. All others would get more and more errors.<br><br>
 *
 * This class finds the edges, {@link EdgeKernels} filters their pixels. One object per thread, because it has scratch memory. See {@link LoopFilterInfo} for the format of the edges, and for "lines"
 * and "units".<br><br>
 *
 * The order is a part of the format, because every edge changes pixels that the next ones look at: superblock by superblock in raster order, and in each of them first all vertical edges of a plane
 * from the left to the right, then all horizontal ones from the top to the bottom.
 */
public final class LoopFilter {

    private static final int SIZE_4 = Vp9Constants.TX_4X4;
    private static final int SIZE_8 = Vp9Constants.TX_8X8;
    private static final int SIZE_16 = Vp9Constants.TX_16X16;
    /** The filters for the four kinds of edges in {@link #edges}. */
    private static final DeblockType[] TYPES = {DeblockType.NARROW, DeblockType.WIDE_8, DeblockType.VP9_16, DeblockType.NARROW};
    /** The lines at the borders of blocks with 32x32 pixels. */
    private static final long BORDERS = 0x000000FF000000FFL;
    private static final long FIRST_LINE = 0xFFL;

    private final EdgeKernels kernels;
    /** The edges that get filtered in the current direction, in the format of {@link LoopFilterInfo}. */
    private final long[] edges = new long[4];
    /** The levels of the chroma units in the current direction, one long per line. */
    private final long[] chromaLevels = new long[8];
    /** {@link DeblockLimits#getIndex} of level 0 for the sharpness of the current frame. */
    private int firstLimits;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for: 8, 10 or 12.
     */
    public LoopFilter(int bitDepth) {
        this.kernels = (bitDepth == 8) ? new ByteEdgeKernels() : new ShortEdgeKernels(bitDepth);
    }

    /**
     * Filters all edges of a superblock in all planes. The superblocks before it have to be filtered already: the one on the left and the ones above and above right. The one on the right has to
     * be reconstructed, because its intra prediction needs the pixels like they were before the filter. Changes up to 7 pixels of every plane on the left side of the superblock and above it.
     * Only for frames with an enabled filter ({@link LoopFilterInfo#isEnabled()}).
     *
     * @param row Superblock row in the frame.
     */
    public void filter(@NotNull DecodingFrame frame, int row, int column) {
        this.firstLimits = DeblockLimits.getIndex(frame.header.loopFilterSharpness, 0);
        this.filterLuma(frame, row, column, true);
        this.filterLuma(frame, row, column, false);
        if (!frame.loopFilter.hasChromaEdges()) return;
        this.filterChroma(frame, row, column, true);
        this.filterChroma(frame, row, column, false);
    }

    /** Filters the luma plane, and also the chroma planes if they have the same edges. */
    private void filterLuma(DecodingFrame frame, int row, int column, boolean vertical) {
        LoopFilterInfo info = frame.loopFilter;
        int start = info.getStart(row, column, vertical);
        if (!this.readEdges(info.data, start + LoopFilterInfo.LUMA_EDGES)) return;
        int linesLeft = getLinesLeft(frame, row, column, vertical);
        int unitsLeft = getLinesLeft(frame, row, column, !vertical);
        if ((linesLeft < 8) || (unitsLeft < 8)) {
            long visible = LoopFilterInfo.getUnits(linesLeft, unitsLeft);
            this.keepEdges(visible, visible);
        }
        this.removeFrameEdge(vertical ? column : row);
        for (int plane = 0; plane < (info.hasChromaEdges() ? 1 : 3); plane++) {
            this.filterPlane(frame.picture, plane, row, column, vertical, info.data, start + LoopFilterInfo.LEVELS);
        }
    }

    /** Filters both chroma planes if they have fewer pixels than the luma plane. */
    private void filterChroma(DecodingFrame frame, int row, int column, boolean vertical) {
        LoopFilterInfo info = frame.loopFilter;
        int start = info.getStart(row, column, vertical);
        if (!this.readEdges(info.data, start + LoopFilterInfo.CHROMA_EDGES)) return;
        int linesLeft = getLinesLeft(frame, row, column, vertical);
        int unitsLeft = getLinesLeft(frame, row, column, !vertical);
        // How often the number of luma lines and luma units gets halved
        int lineShift = vertical ? frame.header.format.chromaShiftX() : frame.header.format.chromaShiftY();
        int unitShift = vertical ? frame.header.format.chromaShiftY() : frame.header.format.chromaShiftX();
        if ((linesLeft < 8) || (unitsLeft < 8)) {
            // If the size of the frame in luma units is odd, only the first half of the last chroma line and the last chroma units can be visible. The middle of that line never gets filtered, but the
            // middle of these units only gets skipped for horizontal edges.
            int wholeLines = linesLeft >> lineShift;
            if ((linesLeft & lineShift) != 0) {
                // The largest filter would reach over the end of the frame
                long[] edges = this.edges;
                long tooLarge = edges[SIZE_16] & (FIRST_LINE << (8 * wholeLines));
                edges[SIZE_16] ^= tooLarge;
                edges[SIZE_8] |= tooLarge;
            }
            int units = (unitsLeft + unitShift) >> unitShift;
            this.keepEdges(LoopFilterInfo.getUnits((linesLeft + lineShift) >> lineShift, units), LoopFilterInfo.getUnits(wholeLines, vertical ? units : (unitsLeft >> unitShift)));
        }
        this.removeFrameEdge(vertical ? column : row);
        // The level of a chroma unit is the one of its first luma unit
        for (int line = 0; line < (8 >> lineShift); line++) {
            long levels = info.data[start + LoopFilterInfo.LEVELS + (line << lineShift)];
            this.chromaLevels[line] = (unitShift == 0) ? levels : halveUnits(levels);
        }
        this.filterPlane(frame.picture, 1, row, column, vertical, this.chromaLevels, 0);
        this.filterPlane(frame.picture, 2, row, column, vertical, this.chromaLevels, 0);
    }

    /** Only keeps the levels of every second unit. */
    private static long halveUnits(long levels) {
        levels &= 0x00FF00FF00FF00FFL;
        levels = (levels | (levels >>> 8)) & 0x0000FFFF0000FFFFL;
        return (levels | (levels >>> 16)) & 0xFFFFFFFFL;
    }

    /** Size of the frame from the start of a superblock on, in luma units but not more than 8: the number of columns for vertical edges, the number of rows for horizontal ones. */
    private static int getLinesLeft(DecodingFrame frame, int row, int column, boolean vertical) {
        return Math.min(8, vertical ? (frame.header.miCols - (column << 3)) : (frame.header.miRows - (row << 3)));
    }

    /**
     * Reads the masks of a plane into {@link #edges}.
     *
     * @return False if there are no edges.
     */
    private boolean readEdges(long[] data, int start) {
        long edges4 = data[start + SIZE_4];
        long edges8 = data[start + SIZE_8];
        long edges16 = data[start + SIZE_16];
        long middle = data[start + LoopFilterInfo.MIDDLE];
        if ((edges4 | edges8 | edges16 | middle) == 0L) return false;
        long[] edges = this.edges;
        // The borders of 32x32 pixels always use a larger filter than the smallest one
        edges[SIZE_4] = edges4 & ~BORDERS;
        edges[SIZE_8] = edges8 | (edges4 & BORDERS);
        edges[SIZE_16] = edges16;
        edges[LoopFilterInfo.MIDDLE] = middle;
        return true;
    }

    /** Removes everything outside of the frame. */
    private void keepEdges(long visible, long visibleMiddle) {
        long[] edges = this.edges;
        edges[SIZE_4] &= visible;
        edges[SIZE_8] &= visible;
        edges[SIZE_16] &= visible;
        edges[LoopFilterInfo.MIDDLE] &= visibleMiddle;
    }

    /** The edges of the frame itself don't get filtered, but the ones in the middle of the units there do. */
    private void removeFrameEdge(int superblock) {
        if (superblock == 0) this.keepEdges(~FIRST_LINE, -1L);
    }

    private void filterPlane(Vp9Frame picture, int plane, int row, int column, boolean vertical, long[] levels, int firstLevels) {
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        PixelFormat format = picture.format;
        int pixelShift = format.pixelShift();
        int position = Vp9Frame.ORIGIN + (row * (64 >> format.shiftY(plane)) * stride) + ((column * (64 >> format.shiftX(plane))) << pixelShift);
        // Distance between two neighbor pixels on different sides of an edge
        int step = vertical ? (1 << pixelShift) : stride;
        // Distance between the starts of two units
        int unitDistance = vertical ? (8 * stride) : (8 << pixelShift);
        long[] edges = this.edges;
        for (long left = edges[SIZE_4] | edges[SIZE_8] | edges[SIZE_16] | edges[LoopFilterInfo.MIDDLE]; left != 0L; ) {
            int line = Long.numberOfTrailingZeros(left) >> 3;
            int shift = line << 3;
            left &= ~(0xFFL << shift);
            long lineLevels = levels[firstLevels + line];
            // The edges in the middle have to be the last ones, because they change pixels that the filters for the start of the units read
            for (int kind = 0; kind < TYPES.length; kind++) {
                int lineEdges = (int) (edges[kind] >>> shift) & 0xFF;
                if (lineEdges == 0) continue;
                DeblockType type = TYPES[kind];
                int unitPosition = position + ((shift + ((kind == LoopFilterInfo.MIDDLE) ? 4 : 0)) * step);
                // Units without an edge have level 0 here, and all others a higher one
                long units = lineLevels & LoopFilterInfo.spreadBits(lineEdges);
                while (units != 0L) {
                    int skipped = Long.numberOfTrailingZeros(units) >> 3;
                    units >>>= skipped << 3;
                    unitPosition += skipped * unitDistance;
                    int level = (int) units & 0xFF;
                    // The number of units with the same level. It's 8 if there is no other one.
                    int count = Long.numberOfTrailingZeros(units ^ (level * LoopFilterInfo.ONES)) >> 3;
                    if (vertical) this.kernels.filterVertical(pixels, unitPosition, stride, count, type, this.firstLimits + level);
                    else this.kernels.filterHorizontal(pixels, unitPosition, stride, count, type, this.firstLimits + level);
                    if (count == 8) break;
                    units >>>= count << 3;
                    unitPosition += count * unitDistance;
                }
            }
        }
    }

}
