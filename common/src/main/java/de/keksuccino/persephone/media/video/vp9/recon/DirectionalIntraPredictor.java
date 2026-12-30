package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.IntraLanes;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;

/**
 * The intra prediction modes with an angle (section 8.5.1 of the specification). One object per thread, because it has scratch memory.<br><br>
 *
 * All pixels on a line in the direction of the mode are the same, so every row of a block is a copy of the row above it (or of the one two rows above), only shifted by some pixels. That's why
 * the predictor first calculates one long line of pixels that has all rows as overlapping parts. Then it copies them to the block.<br><br>
 *
 * There is one subclass per size of a pixel in the memory, which calculates the averages. Pixels in the arrays of this class have a number n and start at the byte {@code n << pixelShift}. All other
 * offsets, strides and steps count bytes, and sizes count pixels.
 */
abstract class DirectionalIntraPredictor {

    /** The pixels next to the block, in an order that depends on the mode. */
    final byte[] edge;
    /** Averages of two neighbors of the edge: AVG2(n) is Round2(edge[n] + edge[n + 1], 1). */
    final byte[] averages2;
    /** Averages of three neighbors of the edge: AVG3(n) is Round2(edge[n] + 2 * edge[n + 1] + edge[n + 2], 2). */
    final byte[] averages3;
    /** Both averages alternately, for the modes that move by two pixels per row. */
    final byte[] line;
    private final int pixelShift;

    /**
     * @param pixelShift See {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat#pixelShift()}.
     */
    DirectionalIntraPredictor(int pixelShift) {
        this.edge = new byte[((2 * 32) + 24) << pixelShift];
        this.averages2 = new byte[((2 * 32) + 24) << pixelShift];
        this.averages3 = new byte[((2 * 32) + 24) << pixelShift];
        this.line = new byte[((3 * 32) + 16) << pixelShift];
        this.pixelShift = pixelShift;
    }

    /** Sets the pixels of {@link #edge} from {@code first} on to the one in front of them. Can write up to 7 pixels more, like all of these methods. */
    abstract void extendEdge(int first, int count);

    /** Calculates {@link #averages2}. */
    abstract void average2(int first, int count);

    /** Calculates {@link #averages3}. */
    abstract void average3(int first, int count);

    /** Writes pairs of AVG2 and AVG3 into {@link #line}, starting with AVG2(0). */
    abstract void interleave(int count);

    /**
     * Predicts a block.
     *
     * @param mode D45_PRED to D63_PRED.
     * @param above The row above the block, with the pixel at the top left of the block in front of it. D45_PRED and D63_PRED read 8 pixels for a block size of 4.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     */
    final void predict(byte[] target, int offset, int stride, int size, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        switch (mode) {
            case Vp9Constants.D45_PRED -> this.predict45(target, offset, stride, size, above, aboveOffset);
            case Vp9Constants.D63_PRED -> this.predict63(target, offset, stride, size, above, aboveOffset);
            case Vp9Constants.D207_PRED -> this.predict207(target, offset, stride, size, left, leftOffset, leftStep);
            default -> {
                // The edge goes from the bottom left pixel over the corner to the right end of the row above
                for (int n = size - 1; n >= 0; n--, leftOffset += leftStep) this.copyPixel(left, leftOffset, this.edge, n << this.pixelShift);
                this.copyPixel(above, aboveOffset - (1 << this.pixelShift), this.edge, size << this.pixelShift);
                this.copy(above, aboveOffset, this.edge, (size + 1) << this.pixelShift, size);
                switch (mode) {
                    case Vp9Constants.D135_PRED -> this.predict135(target, offset, stride, size);
                    case Vp9Constants.D117_PRED -> this.predict117(target, offset, stride, size);
                    default -> this.predict153(target, offset, stride, size);
                }
            }
        }
    }

    /**
     * Copies the row above to the edge, and extends it to the right with its last pixel.
     *
     * @return Number of pixels before the extension.
     */
    private int loadAbove(byte[] above, int aboveOffset, int size) {
        // Only blocks with 4x4 pixels can have different pixels above right of them. For larger ones, it's always the last pixel again.
        int length = Math.max(size, 8);
        this.copy(above, aboveOffset, this.edge, 0, length);
        this.extendEdge(length, size + 8);
        return length;
    }

    /** Row n starts with AVG3(n). */
    private void predict45(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset) {
        int length = this.loadAbove(above, aboveOffset, size);
        this.average3(0, 2 * size);
        // The last pixel of 4x4 blocks doesn't get averaged with the one before it. It makes no difference for larger blocks.
        this.copyPixel(this.edge, (length - 1) << this.pixelShift, this.averages3, ((2 * size) - 2) << this.pixelShift);
        for (int y = 0; y < size; y++, offset += stride) this.copyPart(this.averages3, y, target, offset, size);
    }

    /** The rows 2n start with AVG2(n), the rows 2n + 1 with AVG3(n). */
    private void predict63(byte[] target, int offset, int stride, int size, byte[] above, int aboveOffset) {
        this.loadAbove(above, aboveOffset, size);
        this.average2(0, size + (size >> 1));
        this.average3(0, size + (size >> 1));
        for (int n = 0; n < (size >> 1); n++, offset += 2 * stride) {
            this.copyPart(this.averages2, n, target, offset, size);
            this.copyPart(this.averages3, n, target, offset + stride, size);
        }
    }

    /** Row n is AVG2(n), AVG3(n), AVG2(n + 1), AVG3(n + 1) and so on, with the left column as edge. */
    private void predict207(byte[] target, int offset, int stride, int size, byte[] left, int leftOffset, int leftStep) {
        for (int n = 0; n < size; n++, leftOffset += leftStep) this.copyPixel(left, leftOffset, this.edge, n << this.pixelShift);
        this.extendEdge(size, (size >> 1) + 8);
        this.interleave(size + (size >> 1));
        for (int y = 0; y < size; y++, offset += stride) this.copyPart(this.line, 2 * y, target, offset, size);
    }

    /** Row 0 starts with AVG3 of the corner and its neighbors, and every row starts one pixel before the row above. */
    private void predict135(byte[] target, int offset, int stride, int size) {
        this.average3(0, 2 * size);
        for (int n = size - 1; n >= 0; n--, offset += stride) this.copyPart(this.averages3, n, target, offset, size);
    }

    /**
     * The first two rows are AVG2 and AVG3, starting at the corner. Every other row is the one two rows above, moved to the right by one pixel. The pixels that move in on the left are AVG3 of the
     * left column, alternately for the even and the odd rows.
     */
    private void predict117(byte[] target, int offset, int stride, int size) {
        this.average2(size, size);
        this.average3(0, 2 * size);
        byte[] even = this.averages2;
        byte[] odd = this.line;
        int half = size >> 1;
        this.copyPart(this.averages3, size - 1, odd, size << this.pixelShift, size);
        for (int n = 1; n < half; n++) {
            this.copyPixel(this.averages3, (size - (2 * n)) << this.pixelShift, even, (size - n) << this.pixelShift);
            this.copyPixel(this.averages3, (size - (2 * n) - 1) << this.pixelShift, odd, (size - n) << this.pixelShift);
        }
        for (int n = size; n > half; n--, offset += 2 * stride) {
            this.copyPart(even, n, target, offset, size);
            this.copyPart(odd, n, target, offset + stride, size);
        }
    }

    /** Like {@link #predict207}, but from the bottom to the top. The row above the block follows after the corner, only with AVG3. */
    private void predict153(byte[] target, int offset, int stride, int size) {
        this.interleave(size);
        this.average3(size, size);
        this.copyPart(this.averages3, size, this.line, (2 * size) << this.pixelShift, size);
        for (int n = 2 * (size - 1); n >= 0; n -= 2, offset += stride) this.copyPart(this.line, n, target, offset, size);
    }

    private void copyPixel(byte[] source, int position, byte[] target, int offset) {
        target[offset] = source[position];
        if (this.pixelShift != 0) target[offset + 1] = source[position + 1];
    }

    /** Copies some pixels of an array of this class, starting with pixel n. */
    private void copyPart(byte[] source, int n, byte[] target, int offset, int size) {
        this.copy(source, n << this.pixelShift, target, offset, size);
    }

    private void copy(byte[] source, int position, byte[] target, int offset, int size) {
        int bytes = size << this.pixelShift;
        if (bytes == 4) {
            IntraLanes.setInt(target, offset, IntraLanes.getInt(source, position));
            return;
        }
        for (int x = 0; x < bytes; x += 8) IntraLanes.setLong(target, offset + x, IntraLanes.getLong(source, position + x));
    }

}
