package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.writeChroma;

/**
 * Filters the blocks of a stripe of 8-bit video. Before a block gets into the queue, this tries the {@link ByteCdefSmoothFilter}, which is faster for smooth blocks.
 */
final class ByteCdefPlaneFilter extends CdefPlaneFilter {

    /** Differences up to this number fit into 8 bits. */
    private static final int MAX_LOW_CONTRAST = 127;

    private final ByteCdefContrast contrast = new ByteCdefContrast();
    /** If {@link #contrast} knows about the current row. */
    private boolean contrastStarted;
    /** The result of {@link ByteCdefSmoothFilter}. */
    private final long[] smoothRows = new long[8];

    /**
     * The parameters are the ones of {@link CdefSource}.
     */
    ByteCdefPlaneFilter(int plane, boolean both, int blockRows) {
        super(new ByteCdefSource(plane, both, blockRows), new ByteCdefBatch(), new ByteCdefCrossFilter(both ? 2 : 1), 8);
    }

    @Override
    void startRow(int row) {
        super.startRow(row);
        this.contrastStarted = false;
    }

    @Override
    void filter(int column, int direction, int primaryStrength, int secondaryStrength) {
        int edges = this.getEdges(column);
        int position = this.position + (column * 8);
        int picturePosition = this.picturePosition + (column * this.source.pictureBlockBytes);
        if ((edges == 0) && (secondaryStrength == 0) && ByteCdefSmoothFilter.filterPrimary(this.source, position, direction, primaryStrength, this.damping, this.smoothRows)) {
            this.writeSmoothBlock(picturePosition);
            return;
        }
        if (!this.contrastStarted) this.contrast.startRow(this.source, this.row, this.columnCount);
        this.contrastStarted = true;
        int contrast = this.contrast.get(column);
        if ((edges == 0) && (secondaryStrength != 0) && ByteCdefSmoothFilter.isPromising(contrast, primaryStrength, secondaryStrength, this.damping)) {
            if (ByteCdefSmoothFilter.filter(this.source, position, direction, primaryStrength, secondaryStrength, this.damping, this.smoothRows)) {
                this.writeSmoothBlock(picturePosition);
                return;
            }
        }
        int kind = direction | (edges << CdefQueue.EDGES_SHIFT);
        if (contrast > MAX_LOW_CONTRAST) kind |= CdefQueue.FLAG;
        this.queue.add(position, picturePosition, kind, primaryStrength, secondaryStrength);
    }

    private void writeSmoothBlock(int picturePosition) {
        byte[][] planes = this.frame.picture.planes;
        int stride = this.frame.picture.strides[this.source.plane];
        if (this.source.both) {
            // Two loops with a constant length are faster than one with a variable length
            for (int row = 0; row < 4; row++) {
                writeChroma(planes[1], planes[2], picturePosition + (row * stride), this.smoothRows[row]);
            }
            if (this.source.blockRows == 4) return;
            for (int row = 4; row < 8; row++) {
                writeChroma(planes[1], planes[2], picturePosition + (row * stride), this.smoothRows[row]);
            }
        } else {
            byte[] pixels = planes[this.source.plane];
            for (int row = 0; row < 8; row++) {
                LONGS.set(pixels, picturePosition + (row * stride), this.smoothRows[row]);
            }
        }
    }

}
