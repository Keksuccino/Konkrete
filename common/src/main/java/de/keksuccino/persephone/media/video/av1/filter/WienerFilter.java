package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;

/**
 * The Wiener filter of loop restoration (section 7.17.4 of the specification): a symmetric filter with 7 taps, first horizontally and then vertically. Every pixel becomes a weighted sum of the pixels around it, and
 * the weights (the taps) come from the video. They always add up to 128. Chroma planes and many luma units only use the 5 taps in the center, the other two are 0 then.<br><br>
 *
 * This class splits the units into pieces with several rows, and {@link WienerLoops} calculates with them. The filter is the same for all bit depths. With one byte per pixel, the pixels get 16 bits first. The ones at
 * even and at odd positions go separate ways then, because that's easier than putting them back in order: the pixels next to an even one are just two odd ones.
 */
final class WienerFilter {

    /** How many rows the vertical pass needs in addition to the filtered ones. They stay in the memory for the next piece. */
    private static final int MORE_ROWS = 6;
    /** Pieces have about so many bytes of pixels. Everything that the loops need for one of them has to fit into the smallest L1 cache, which has 32 KB. */
    private static final int PIECE_BYTES = 4096;
    /** Space between the rows of a piece: the 8 bytes that {@link RestorationRows} needs in front of every row, and the 3 pixels behind it. */
    private static final int ROW_PADDING = RestorationRows.PADDING + 6;

    private final int bitDepth;
    /** The shifts behind both passes, InterRound0 and InterRound1 of the specification. */
    private final int rowShift;
    private final int columnShift;
    /** Gets added to all values between the two passes, so none of them is negative (the variable "offset" of the specification). */
    private final int offset;
    private final WienerLoops loops = new WienerLoops();

    /**
     * @param bitDepth Bits per pixel, 8, 10 or 12.
     */
    WienerFilter(int bitDepth) {
        this.bitDepth = bitDepth;
        this.rowShift = (bitDepth == 12) ? 5 : 3;
        this.columnShift = (bitDepth == 12) ? 9 : 11;
        this.offset = 1 << (bitDepth + 6 - this.rowShift);
    }

    /**
     * Filters the current unit of {@code rows} directly in the picture.
     *
     * @param unit The taps of the unit, in the packed form of {@link RestorationInfo}.
     */
    void filter(@NotNull RestorationRows rows, long unit) {
        WienerLoops loops = this.loops;
        int width = (this.bitDepth == 8) ? rows.width : (2 * rows.width);
        int rowBytes = (width + ROW_PADDING + 7) & ~7;
        int rowInts = rowBytes >> 2;
        int pieceRows = PIECE_BYTES / width;
        // Rows that are left from the piece before, already after the horizontal pass
        int kept = 0;
        for (int y = 0; y < rows.height; y += pieceRows) {
            int count = Math.min(pieceRows, rows.height - y);
            int loaded = count + MORE_ROWS - kept;
            for (int i = 0; i < loaded; i++) {
                rows.load(y - 3 + kept + i, loops.pixels, RestorationRows.PADDING + (i * rowBytes));
            }
            this.filterRows(unit, kept * rowInts, loaded * rowInts);
            this.filterColumns(unit, rowInts, count);
            for (int i = 0; i < count; i++) {
                System.arraycopy(loops.results, i * rowBytes, rows.picture, rows.offset + ((y + i) * rows.stride), width);
            }
            kept = MORE_ROWS;
        }
    }

    /**
     * The horizontal pass for the loaded rows.
     *
     * @param target Index of the first int for the results.
     * @param count Number of ints.
     */
    private void filterRows(long unit, int target, int count) {
        WienerLoops loops = this.loops;
        boolean hasOuterTaps = RestorationInfo.parameter(unit, 3) != 0;
        int negativeTaps = Math.min(0, RestorationInfo.parameter(unit, 3)) + Math.min(0, RestorationInfo.parameter(unit, 4)) + Math.min(0, RestorationInfo.parameter(unit, 5));
        // Every tap exists twice. The clamp of the specification only matters if they add up to less than -64. A pixel can't get less than half of the range too dark or too bright otherwise
        boolean needsClamp = negativeTaps < -32;
        loops.setTaps(unit, 3, ((1 << this.rowShift) >> 1) + (this.offset << this.rowShift));
        loops.maxValue = (4 * this.offset) - 1;
        loops.count = (char) count;
        if (this.bitDepth > 8) {
            for (int tap = 0; tap < 7; tap++) {
                loops.positions[tap] = (char) (RestorationRows.PADDING + (2 * (tap - 3)));
            }
            loops.target = (char) target;
            if (hasOuterTaps) loops.run(WienerLoops.START_ROWS_7);
            if (this.bitDepth == 12) loops.run(hasOuterTaps ? WienerLoops.ROWS_7_12_BITS : WienerLoops.ROWS_5_12_BITS);
            else loops.run(hasOuterTaps ? WienerLoops.ROWS_7 : WienerLoops.ROWS_5);
            if (needsClamp) loops.run(WienerLoops.CLAMP_ROWS);
            return;
        }
        loops.run(WienerLoops.SEPARATE_PIXELS);
        for (int odd = 0; odd < 2; odd++) {
            for (int tap = 0; tap < 7; tap++) {
                int pixel = odd + tap - 3;
                loops.positions[tap] = (char) ((((pixel & 1) == 0) ? WienerLoops.EVEN_PIXELS : WienerLoops.ODD_PIXELS) + RestorationRows.PADDING + (2 * (pixel >> 1)));
            }
            loops.target = (char) ((odd * WienerLoops.ODD_ROWS) + target);
            if (needsClamp) {
                if (hasOuterTaps) loops.run(WienerLoops.START_ROWS_7);
                loops.run(hasOuterTaps ? WienerLoops.ROWS_7 : WienerLoops.ROWS_5);
                loops.run(WienerLoops.CLAMP_ROWS);
            } else {
                loops.run(hasOuterTaps ? WienerLoops.BYTE_ROWS_7 : WienerLoops.BYTE_ROWS_5);
            }
        }
    }

    /**
     * The vertical pass. It also moves the last rows to the start, for the next piece.
     *
     * @param rowInts Number of ints per row.
     * @param rows Number of rows that get filtered.
     */
    private void filterColumns(long unit, int rowInts, int rows) {
        WienerLoops loops = this.loops;
        boolean hasOuterTaps = RestorationInfo.parameter(unit, 0) != 0;
        // The offset is in the sums 128 times, because that's the sum of all taps
        loops.setTaps(unit, 0, ((1 << this.columnShift) >> 1) - (this.offset << 7));
        loops.maxValue = (1 << this.bitDepth) - 1;
        loops.count = (char) (rows * rowInts);
        int halves = (this.bitDepth == 8) ? 2 : 1;
        for (int odd = 0; odd < halves; odd++) {
            int first = odd * WienerLoops.ODD_ROWS;
            for (int tap = 0; tap < 7; tap++) {
                loops.positions[tap] = (char) (first + (tap * rowInts));
            }
            loops.target = (char) (odd * WienerLoops.ODD_RESULTS);
            if (hasOuterTaps) loops.run(WienerLoops.START_COLUMNS_7);
            if (this.bitDepth == 12) loops.run(hasOuterTaps ? WienerLoops.COLUMNS_7_12_BITS : WienerLoops.COLUMNS_5_12_BITS);
            else loops.run(hasOuterTaps ? WienerLoops.COLUMNS_7 : WienerLoops.COLUMNS_5);
            System.arraycopy(loops.rows, first + (rows * rowInts), loops.rows, first, MORE_ROWS * rowInts);
        }
        if (this.bitDepth == 8) loops.run(WienerLoops.JOIN_RESULTS);
    }

}
