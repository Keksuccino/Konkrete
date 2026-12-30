package de.keksuccino.persephone.media.video.vp8.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ReferenceWindow;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vp8.parse.MacroblockCommands;
import de.keksuccino.persephone.media.video.vpx.SubpelFilters;
import de.keksuccino.persephone.media.video.vpx.SubpelPredictor;

/**
 * Inter prediction of macroblocks (section 18 of RFC 6386). One object per thread, because it has scratch memory.
 */
final class InterPredictor {

    // How many pixels the filters read before and after a block
    private static final int PIXELS_BEFORE = 3;
    private static final int PIXELS_AFTER = 4;
    /** The highest version that the specification defines. All others count as version 0. */
    private static final int MAX_VERSION = 3;
    /** Removes the fractions of packed motion vectors for the chroma planes. Version 3 only has whole pixels there. */
    private static final int WHOLE_CHROMA_PIXELS = 0xFFF8FFF8;

    private final SubpelPredictor predictor = new SubpelPredictor();
    private final ReferenceWindow window = new ReferenceWindow(0);
    /** The motion vectors of the four subblocks of a quarter. */
    private final int[] quarterMvs = new int[4];
    /** The motion vectors of the four subblocks of the chroma planes. */
    private final int[] chromaMvs = new int[4];

    // The current macroblock
    private Vp8Frame picture;
    private Vp8Frame reference;
    private int filter;
    /** Position of the last row and column of the luma plane, including the parts of the last macroblocks that are outside of the picture. */
    private int lastX;
    private int lastY;

    /**
     * See {@link ReconstructionContext#clearFrame()}.
     */
    void clearFrame() {
        this.picture = null;
        this.reference = null;
        this.window.pixels = null;
    }

    /**
     * Predicts all planes of an inter macroblock.
     *
     * @param position Index of the first motion vector, see {@link MacroblockCommands}.
     * @param mode How many motion vectors there are.
     * @return Index of the first int after them.
     */
    int predict(DecodingFrame frame, int[] data, int position, int mode, int reference, int mbRow, int mbCol) {
        this.picture = frame.picture;
        this.reference = frame.references[reference];
        int version = frame.header.version;
        this.filter = ((version == 0) || (version > MAX_VERSION)) ? SubpelFilters.SIX_TAP : SubpelFilters.BILINEAR;
        this.lastX = (frame.header.mbCols << 4) - 1;
        this.lastY = (frame.header.mbRows << 4) - 1;
        int chromaMask = (version == MAX_VERSION) ? WHOLE_CHROMA_PIXELS : -1;
        int x = mbCol << 4;
        int y = mbRow << 4;
        if (mode == MacroblockCommands.MV_PER_MACROBLOCK) {
            int mv = data[position];
            this.predictLuma(x, y, 16, 16, mv);
            this.predictChroma(x >> 1, y >> 1, 8, 8, mv & chromaMask);
            return position + 1;
        }
        int[] chromaMvs = this.chromaMvs;
        if (mode == MacroblockCommands.MV_PER_QUARTER) {
            for (int i = 0; i < 4; i++) chromaMvs[i] = data[position + i] & chromaMask;
            this.predictFour(data, position, false, x, y, 8);
            position += 4;
        } else {
            int[] quarterMvs = this.quarterMvs;
            for (int i = 0; i < 4; i++) {
                int column = (i & 1) << 1;
                int row = i & 2;
                int first = position + (row * 4) + column;
                quarterMvs[0] = data[first];
                quarterMvs[1] = data[first + 1];
                quarterMvs[2] = data[first + 4];
                quarterMvs[3] = data[first + 5];
                chromaMvs[i] = average(quarterMvs) & chromaMask;
                this.predictFour(quarterMvs, 0, false, x + (column * 4), y + (row * 4), 4);
            }
            position += 16;
        }
        this.predictFour(chromaMvs, 0, true, x >> 1, y >> 1, 4);
        return position;
    }

    /**
     * Averages the motion vectors of four luma subblocks, for the chroma subblock that belongs to them.
     */
    private static int average(int[] mvs) {
        int row = 0;
        int column = 0;
        for (int mv : mvs) {
            row += MacroblockCommands.mvRow(mv);
            column += MacroblockCommands.mvColumn(mv);
        }
        // Rounded to the nearest number, and away from 0 in the middle. Divisions round towards 0
        return MacroblockCommands.packMv((row + ((row < 0) ? -2 : 2)) / 4, (column + ((column < 0) ? -2 : 2)) / 4);
    }

    /**
     * Predicts four blocks that form a square. Neighbors with the same motion vector get predicted together.
     *
     * @param size Width and height of one block.
     */
    private void predictFour(int[] mvs, int first, boolean chroma, int x, int y, int size) {
        int topLeft = mvs[first];
        int topRight = mvs[first + 1];
        int bottomLeft = mvs[first + 2];
        int bottomRight = mvs[first + 3];
        if ((topLeft == bottomLeft) && (topRight == bottomRight)) {
            this.predictPair(chroma, x, y, size, size * 2, topLeft, topRight);
        } else {
            this.predictPair(chroma, x, y, size, size, topLeft, topRight);
            this.predictPair(chroma, x, y + size, size, size, bottomLeft, bottomRight);
        }
    }

    private void predictPair(boolean chroma, int x, int y, int width, int height, int left, int right) {
        if (left == right) {
            this.predictBlock(chroma, x, y, width * 2, height, left);
        } else {
            this.predictBlock(chroma, x, y, width, height, left);
            this.predictBlock(chroma, x + width, y, width, height, right);
        }
    }

    private void predictBlock(boolean chroma, int x, int y, int width, int height, int mv) {
        if (chroma) {
            this.predictChroma(x, y, width, height, mv);
        } else {
            this.predictLuma(x, y, width, height, mv);
        }
    }

    private void predictLuma(int x, int y, int width, int height, int mv) {
        int row = MacroblockCommands.mvRow(mv);
        int column = MacroblockCommands.mvColumn(mv);
        this.predictPlane(0, this.lastX, this.lastY, x, y, x + (column >> 2), y + (row >> 2), (column & 3) << 2, (row & 3) << 2, width, height);
    }

    /**
     * The chroma planes have half the size, so the units of the motion vector are 1/8 pixels.
     */
    private void predictChroma(int x, int y, int width, int height, int mv) {
        int row = MacroblockCommands.mvRow(mv);
        int column = MacroblockCommands.mvColumn(mv);
        for (int plane = 1; plane < 3; plane++) {
            this.predictPlane(plane, this.lastX >> 1, this.lastY >> 1, x, y, x + (column >> 3), y + (row >> 3), (column & 7) << 1, (row & 7) << 1, width, height);
        }
    }

    /**
     * @param x Position of the block.
     * @param sourceX Position of the block in the reference frame.
     * @param fractionX The part of it that's between two pixels, in units of 1/16 pixels.
     */
    private void predictPlane(int plane, int lastX, int lastY, int x, int y, int sourceX, int sourceY, int fractionX, int fractionY, int width, int height) {
        int left = 0;
        int top = 0;
        int windowWidth = width;
        int windowHeight = height;
        if (fractionX != 0) {
            left = PIXELS_BEFORE;
            windowWidth += PIXELS_BEFORE + PIXELS_AFTER;
        }
        if (fractionY != 0) {
            top = PIXELS_BEFORE;
            windowHeight += PIXELS_BEFORE + PIXELS_AFTER;
        }
        ReferenceWindow window = this.window;
        window.select(this.reference.planes[plane], Vp8Frame.ORIGIN, this.reference.strides[plane], lastX, lastY, sourceX - left, sourceY - top, windowWidth, windowHeight);
        int stride = this.picture.strides[plane];
        this.predictor.predict(window.pixels, window.offset + (top * window.stride) + left, window.stride, this.filter, fractionX, fractionY, width, height, this.picture.planes[plane], Vp8Frame.ORIGIN + (y * stride) + x, stride, false);
    }

}
