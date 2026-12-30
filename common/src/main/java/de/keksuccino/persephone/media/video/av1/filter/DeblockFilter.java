package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockLimits;
import de.keksuccino.persephone.media.video.decoder.pixel.DeblockType;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The deblocking filter (section 7.14 of the specification). It smooths the edges between blocks and between the transform blocks inside of them, because the compression makes
 * them visible as a grid. One object per thread.<br><br>
 *
 * Two things decide what happens to an edge:
 * <ul>
 *     <li>The level of the blocks (see {@link DeblockLevels}) tells how large the step between both sides can be. Larger steps are real edges of the picture and stay.</li>
 *     <li>The size of the transform blocks on both sides tells how many pixels can change: up to 6 on each side for luma, and up to 2 for chroma.</li>
 * </ul>
 * <b>All vertical edges of an area have to be filtered before its horizontal ones</b>, because those have to work with the changed pixels.<br><br>
 *
 * Edges get filtered in pieces of 8 pixels (two units of {@link DeblockEdges}). This class finds them, and the {@link EdgeKernels} calculate with their pixels.<br><br>
 *
 * The object is only for frames with one bit depth.
 */
public final class DeblockFilter {

    /** The level bits of all units of a segment. */
    private static final long UNIT_LEVELS = DeblockEdges.LEVEL_MASK * 0x0101010101010101L;

    private final EdgeKernels kernels;
    /** {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat#pixelShift()} of all frames. */
    private final int pixelShift;
    /** Index of the limits of level 0 for the sharpness of the current frame. */
    private int firstLimits;

    /**
     * @param bitDepth Bits per pixel of all frames that the object gets used for.
     */
    public DeblockFilter(int bitDepth) {
        this.kernels = (bitDepth == 8) ? new ByteEdgeKernels() : new ShortEdgeKernels(bitDepth);
        this.pixelShift = (bitDepth == 8) ? 0 : 1;
    }

    /** Filters all vertical edges of a superblock row. All blocks of the row have to be reconstructed. */
    public void filterVerticalEdges(@NotNull DecodingFrame frame, int superblockRow) {
        this.filterEdges(frame, superblockRow, true);
    }

    /**
     * Filters all horizontal edges of a superblock row, including the ones at its top. The horizontal edges of the row above and the vertical edges of both rows have to be done.
     */
    public void filterHorizontalEdges(@NotNull DecodingFrame frame, int superblockRow) {
        this.filterEdges(frame, superblockRow, false);
    }

    private void filterEdges(DecodingFrame frame, int superblockRow, boolean vertical) {
        if (!frame.deblock.isEnabled()) return;
        FrameHeader header = frame.header;
        this.firstLimits = DeblockLimits.getIndex(header.loopFilterSharpness, 0);
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            boolean chroma = plane > 0;
            if (chroma && (header.loopFilterLevel[plane + 1] == 0)) continue;
            // Size of the picture and the superblock in units of 4 pixels of the plane. Units that start outside of the picture don't get filtered.
            int shiftX = chroma ? frame.sequence.subsamplingX : 0;
            int shiftY = chroma ? frame.sequence.subsamplingY : 0;
            int columns = (header.frameWidth + (4 << shiftX) - 1) >> (2 + shiftX);
            int rows = (header.frameHeight + (4 << shiftY) - 1) >> (2 + shiftY);
            int height = frame.superblockSize4 >> shiftY;
            int firstRow = superblockRow * height;
            int endRow = Math.min(rows, firstRow + height);
            DeblockEdges edges = frame.deblock.getEdges(vertical, chroma);
            long[] units = edges.units[(plane == 2) ? 1 : 0];
            if (vertical) {
                this.filterVertical(frame.picture, plane, edges, units, columns, firstRow, endRow);
            } else {
                this.filterHorizontal(frame.picture, plane, edges, units, columns, firstRow, endRow);
            }
        }
    }

    private void filterVertical(Av1Frame picture, int plane, DeblockEdges edges, long[] units, int columns, int firstRow, int endRow) {
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        byte[] masks = edges.masks;
        int unitShift = 2 + this.pixelShift;
        for (int row = firstRow; row < endRow; row += DeblockEdges.SEGMENT_LENGTH) {
            int firstSegment = (row >> DeblockEdges.SEGMENT_SHIFT) * edges.segmentStep;
            int visible = getVisibleUnits(endRow - row);
            int position = Av1Frame.ORIGIN + (row * 4 * stride);
            for (int first = 0; first < columns; first += 8) {
                // The masks of 8 columns at once. Nothing gets filtered at the edge of the picture, so the first column never has edges.
                for (long left = getMasks(masks, firstSegment + first, columns - first, (first == 0) ? ~0xFFL : -1L); left != 0L; ) {
                    int index = Long.numberOfTrailingZeros(left) >> 3;
                    int mask = (int) (left >>> (index << 3)) & visible;
                    left &= ~(0xFFL << (index << 3));
                    int segment = firstSegment + first + index;
                    this.filterSegment(pixels, position + ((first + index) << unitShift), stride, true, plane > 0, combineUnits(units[segment], units[segment - 1], mask));
                }
            }
        }
    }

    private void filterHorizontal(Av1Frame picture, int plane, DeblockEdges edges, long[] units, int columns, int firstRow, int endRow) {
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        byte[] masks = edges.masks;
        int lineStep = edges.lineStep;
        int unitShift = 2 + this.pixelShift;
        int segments = (columns + DeblockEdges.SEGMENT_LENGTH - 1) >> DeblockEdges.SEGMENT_SHIFT;
        for (int row = Math.max(1, firstRow); row < endRow; row++) {
            int firstSegment = row * lineStep;
            int position = Av1Frame.ORIGIN + (row * 4 * stride);
            for (int first = 0; first < segments; first += 8) {
                for (long left = getMasks(masks, firstSegment + first, segments - first, -1L); left != 0L; ) {
                    int index = Long.numberOfTrailingZeros(left) >> 3;
                    int column = (first + index) << DeblockEdges.SEGMENT_SHIFT;
                    int mask = (int) (left >>> (index << 3)) & getVisibleUnits(columns - column);
                    left &= ~(0xFFL << (index << 3));
                    int segment = firstSegment + first + index;
                    this.filterSegment(pixels, position + (column << unitShift), stride, false, plane > 0, combineUnits(units[segment], units[segment - lineStep], mask));
                }
            }
        }
    }

    /**
     * Reads the masks of up to 8 neighbor segments as one long.
     *
     * @param segments The number of segments that are left in the picture. The others are 0 in the result.
     * @param keep The bits of the result that are allowed.
     */
    private static long getMasks(byte[] masks, int segment, int segments, long keep) {
        long value = (long) LONGS.get(masks, segment) & keep;
        return (segments >= 8) ? value : (value & ((1L << (segments << 3)) - 1L));
    }

    /** A mask with one bit per unit of a segment, without the units after the end of the picture. */
    private static int getVisibleUnits(int unitsLeft) {
        return (1 << Math.min(unitsLeft, DeblockEdges.SEGMENT_LENGTH)) - 1;
    }

    /**
     * Combines the units on both sides of the edges of a segment: the smaller size (section 7.14.3), and the level of the current unit or the one of the previous unit if it's
     * 0.
     *
     * @param mask One bit per unit, set for units with an edge.
     * @return Units in the same format, 0 for the ones without an edge.
     */
    private static long combineUnits(long current, long previous, int mask) {
        // One bit in every unit with an edge, which then gets spread to all bits of the unit
        long edges = (mask * 0x0101010101010101L) & 0x8040201008040201L;
        edges = getNonZeroUnits(edges);
        long level = current & UNIT_LEVELS;
        long hasLevel = getNonZeroUnits(level);
        level |= previous & UNIT_LEVELS & ~hasLevel;
        return (level | (current & previous & ~UNIT_LEVELS)) & edges;
    }

    /** Returns 0xFF for all bytes that aren't 0. They must not be above 0x80. */
    private static long getNonZeroUnits(long units) {
        long bits = (units + 0x7F7F7F7F7F7F7F7FL) & 0x8080808080808080L;
        return (bits << 1) - (bits >>> 7);
    }

    /**
     * Filters all edges in a segment of a line, in pieces of 8 pixels.
     *
     * @param position The first pixel after the edge.
     * @param units The result of {@link #combineUnits}.
     */
    private void filterSegment(byte[] pixels, int position, int stride, boolean vertical, boolean chroma, long units) {
        int pieceDistance = vertical ? (8 * stride) : (8 << this.pixelShift);
        while (units != 0L) {
            int piece = (int) units & 0xFFFF;
            int count = 0;
            // Most of the time, all pieces are the same
            do {
                count++;
                units >>>= 16;
            } while ((units != 0L) && (((int) units & 0xFFFF) == piece));
            int first = piece & 0xFF;
            int second = piece >> 8;
            if ((((first ^ second) & DeblockEdges.SIZE_MASK) == 0) || (first == 0) || (second == 0)) {
                this.filterPieces(pixels, position, stride, vertical, chroma, first, second, count);
            } else {
                this.filterPieces(pixels, position, stride, vertical, chroma, first, 0, count);
                this.filterPieces(pixels, position, stride, vertical, chroma, 0, second, count);
            }
            position += count * pieceDistance;
        }
    }

    /**
     * Filters neighbor pieces with the same units.
     *
     * @param first The first unit of every piece, 0 if it doesn't get filtered.
     * @param second The second unit of every piece, 0 if it doesn't get filtered. If none of them is 0, both have the same size.
     */
    private void filterPieces(byte[] pixels, int position, int stride, boolean vertical, boolean chroma, int first, int second, int count) {
        if (((first | second) & DeblockEdges.LEVEL_MASK) == 0) return;
        int size = (first | second) & DeblockEdges.SIZE_MASK;
        DeblockType type;
        if (size == 0) type = DeblockType.AV1_4;
        else if (chroma) type = DeblockType.AV1_6;
        else type = (size == DeblockEdges.SIZE_16) ? DeblockType.AV1_14 : DeblockType.WIDE_8;
        int firstLimits = this.firstLimits + (first & DeblockEdges.LEVEL_MASK);
        int secondLimits = this.firstLimits + (second & DeblockEdges.LEVEL_MASK);
        if (vertical) this.kernels.filterVertical(pixels, position, stride, count, type, firstLimits, secondLimits);
        else this.kernels.filterHorizontal(pixels, position, stride, count, type, firstLimits, secondLimits);
    }

}
