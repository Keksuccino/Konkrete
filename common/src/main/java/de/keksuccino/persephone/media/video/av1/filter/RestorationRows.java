package de.keksuccino.persephone.media.video.av1.filter;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * Gives the loop restoration filters the unfiltered pixels of a unit, including the ones around it (get_source_sample, section 7.17.6 of the specification).<br><br>
 *
 * {@link #startStripe} comes first. After that, every unit from the left to the right needs these calls:
 * <ol>
 *     <li>{@link #nextUnit}</li>
 *     <li>If the unit gets filtered: {@link #keepRightPixels()}, and then the filter, which gets the rows from {@link #load}.</li>
 *     <li>{@link #finishUnit}</li>
 * </ol>
 * Only the part of the unit inside of one stripe gets filtered at a time. Its rows are numbered from 0 to {@link #height} - 1, the rows around it reach from -3 to
 * {@link #height} + 2. The filters write their results directly into the picture, row after row from top to bottom. That works because they load every row before they
 * overwrite it, and because {@link #keepRightPixels()} saves the pixels that the next unit still needs unfiltered.<br><br>
 *
 * Offsets and strides count bytes, and widths count pixels.
 */
final class RestorationRows {

    /** No unit is wider, because the last one gets less than half a unit (of 256 pixels at most) on top. */
    static final int MAX_WIDTH = 384;
    /** Index of the first byte of the first pixel of the unit in a loaded row, no matter how many bytes a pixel has. */
    static final int PADDING = 8;

    /** {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat#pixelShift()} of the picture. */
    private final int pixelShift;

    byte[] picture;
    int stride;
    /** Width of the unit in pixels. */
    int width;
    int height;
    /** Index of the first pixel of the unit in {@link #picture}. */
    int offset;

    private boolean firstColumn;
    private boolean lastColumn;
    // Sizes in bytes for load, which runs for every row: the unit, and the pixels on both sides of it that the picture has
    private int unitBytes;
    private int leftBytes;
    private int rightBytes;
    private byte[] boundaryRows;
    /** Index of the first pixel of the unit in the two rows above and below the stripe, or -1 where the picture ends. */
    private final int[] above = new int[2];
    private final int[] below = new int[2];
    /** The last 8 bytes of every row of the unit to the left before it got filtered, so 4 or 8 pixels. Only used if that unit got filtered already. */
    private long[] leftPixels = new long[64];
    private long[] rightPixels = new long[64];
    private boolean hasLeftPixels;

    RestorationRows(int pixelShift) {
        this.pixelShift = pixelShift;
    }

    /**
     * Size for arrays of loaded rows. Filters can read 24 pixels behind the unit.
     */
    static int rowSize(int pixelShift) {
        return PADDING + ((MAX_WIDTH + 24) << pixelShift);
    }

    /**
     * Starts a stripe.
     *
     * @param offset Index of its first pixel in the picture.
     * @param boundaryRows The array with the rows around the stripe.
     * @param above0 Index of the first pixel of the second row above the stripe, or -1 if the stripe is at the top of the picture.
     * @param above1 The same for the row directly above the stripe.
     * @param below0 The same for the row directly below the stripe, or -1 if the stripe ends at the bottom of the picture.
     * @param below1 The same for the second row below the stripe. If the picture only has one more row, it's that one again.
     */
    void startStripe(byte @NotNull [] picture, int offset, int stride, int height, byte @NotNull [] boundaryRows, int above0, int above1, int below0, int below1) {
        this.picture = picture;
        this.offset = offset;
        this.stride = stride;
        this.height = height;
        this.boundaryRows = boundaryRows;
        this.above[0] = above0;
        this.above[1] = above1;
        this.below[0] = below0;
        this.below[1] = below1;
        this.width = 0;
        this.hasLeftPixels = false;
        this.firstColumn = true;
    }

    /**
     * Goes to the next unit to the right, or to the first one after {@link #startStripe}. Has to get called for every unit, also for the ones that don't get filtered.
     * Otherwise, all units after them are at the wrong position.
     *
     * @param width Width of the unit in pixels.
     * @param lastColumn If the picture ends behind the unit.
     */
    void nextUnit(int width, boolean lastColumn) {
        if (this.width > 0) {
            this.firstColumn = false;
            this.offset += this.unitBytes;
            for (int i = 0; i < 2; i++) {
                if (this.above[i] >= 0) this.above[i] += this.unitBytes;
                if (this.below[i] >= 0) this.below[i] += this.unitBytes;
            }
        }
        this.width = width;
        this.lastColumn = lastColumn;
        this.unitBytes = width << this.pixelShift;
        this.leftBytes = this.firstColumn ? 0 : (3 << this.pixelShift);
        this.rightBytes = lastColumn ? 0 : (3 << this.pixelShift);
    }

    /** Saves the last pixels of every row for the next unit. Has to get called before the unit gets filtered, otherwise the next one reads pixels that are filtered already. */
    void keepRightPixels() {
        if (this.lastColumn) return;
        int position = this.offset + this.unitBytes - 8;
        for (int row = 0; row < this.height; row++, position += this.stride) this.rightPixels[row] = (long) LONGS.get(this.picture, position);
    }

    /** Has to get called after every unit, no matter if it got filtered. */
    void finishUnit(boolean filtered) {
        this.hasLeftPixels = filtered;
        if (!filtered) return;
        long[] pixels = this.leftPixels;
        this.leftPixels = this.rightPixels;
        this.rightPixels = pixels;
    }

    /**
     * Copies a row of the unit together with the 3 pixels to its left and right. The first pixel of the unit is at {@link #PADDING}.
     *
     * @param row From -3 to {@link #height} + 2.
     * @param target Has at least {@link #rowSize} bytes.
     */
    void load(int row, byte @NotNull [] target) {
        this.load(row, target, PADDING);
    }

    /**
     * The same for any position in the target, so it can have many rows.
     *
     * @param offset Where the first byte of the unit goes. The {@link #PADDING} bytes in front of it can get overwritten too, no matter how many bytes a pixel has. Behind the unit, only the 3 pixels get written. So
     *               rows right behind each other need that much space between them.
     */
    void load(int row, byte @NotNull [] target, int offset) {
        byte[] source = this.picture;
        int position;
        boolean inside = false;
        if ((row < 0) && (this.above[0] >= 0)) {
            source = this.boundaryRows;
            position = this.above[Math.max(row + 2, 0)];
        } else if ((row >= this.height) && (this.below[0] >= 0)) {
            source = this.boundaryRows;
            position = this.below[Math.min(row - this.height, 1)];
        } else {
            row = Math.max(0, Math.min(this.height - 1, row));
            position = this.offset + (row * this.stride);
            inside = true;
        }
        int left = this.leftBytes;
        System.arraycopy(source, position - left, target, offset - left, left + this.unitBytes + this.rightBytes);
        if (this.firstColumn) {
            repeatPixel(target, offset, offset - (3 << this.pixelShift), this.pixelShift);
        } else if (inside && this.hasLeftPixels) {
            LONGS.set(target, offset - PADDING, this.leftPixels[row]);
        }
        if (this.lastColumn) {
            int end = offset + this.unitBytes;
            repeatPixel(target, end - (1 << this.pixelShift), end, this.pixelShift);
        }
    }

    /** Writes a pixel three times to another position of the row. */
    private static void repeatPixel(byte[] row, int pixel, int position, int pixelShift) {
        if (pixelShift == 0) {
            Arrays.fill(row, position, position + 3, row[pixel]);
            return;
        }
        for (int i = position; i < (position + 6); i += 2) {
            row[i] = row[pixel];
            row[i + 1] = row[pixel + 1];
        }
    }

}
