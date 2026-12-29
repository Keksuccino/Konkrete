package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Fills outlines. Keeps memory for its calculations, so use one object for everything that happens on the same thread.<br><br>
 *
 * {@link EdgeList} turns the outline into straight edges, and {@link CoverageBand} calculates the exact area that they cover. Large shapes get split into bands of rows, which happen one after another from top to bottom.
 */
public final class Rasterizer {

    /** Everything farther away than this from the origin gets ignored. */
    private static final int CLIP_LIMIT = 1 << 22;

    private final EdgeList edges = new EdgeList();
    private final CoverageBand coverage = new CoverageBand();
    /** For every band the first edge that starts in it, or -1. {@link #next} has the other ones. */
    private int[] firstEdges = new int[16];
    private int[] next = new int[64];
    /** The edges that touch the current band. */
    private int[] active = new int[64];

    /**
     * Calculates how much of every pixel is inside of an outline. The mask gets the size of the shape, as far as it's inside of the clip rectangle.
     *
     * @param clipLeft Nothing outside of this rectangle gets drawn, and the pixels inside of it are the same as without it. Use the visible area for shapes that can get large, because the size of the
     * mask is limited. If the mask gets blurred, the rectangle has to be larger than the canvas by {@link Blur#getPadding(double)}.
     * @param clipRight The first column that isn't visible anymore, like the bottom.
     * @return False if nothing of the shape is inside of the clip rectangle, or if the shape is unreasonably large. That means coordinates from 4194304 on, or a mask with more than 67108864 pixels
     * (8192 x 8192). The mask is empty then.
     */
    public boolean fill(@NotNull Outline outline, int clipLeft, int clipTop, int clipRight, int clipBottom, @NotNull Mask target) {
        target.clear();
        clipLeft = Math.max(clipLeft, -CLIP_LIMIT);
        clipTop = Math.max(clipTop, -CLIP_LIMIT);
        clipRight = Math.min(clipRight, CLIP_LIMIT);
        clipBottom = Math.min(clipBottom, CLIP_LIMIT);
        if ((clipLeft >= clipRight) || (clipTop >= clipBottom) || !this.edges.read(outline, clipLeft, clipTop, clipRight, clipBottom)) return false;
        int left = Math.max(clipLeft, this.edges.left >> EdgeList.FRACTION_BITS);
        int top = Math.max(clipTop, this.edges.top >> EdgeList.FRACTION_BITS);
        int right = Math.min(clipRight, (this.edges.right + EdgeList.ONE - 1) >> EdgeList.FRACTION_BITS);
        int bottom = Math.min(clipBottom, (this.edges.bottom + EdgeList.ONE - 1) >> EdgeList.FRACTION_BITS);
        if ((left >= right) || (top >= bottom) || (((long) (right - left) * (bottom - top)) > Mask.MAX_PIXELS)) return false;
        target.reset(left, top, right - left, bottom - top);
        int rows = this.coverage.setSize(target.width, target.height);
        int start = 0;
        for (int part = 0; part < this.edges.partCount; part++) {
            int end = this.edges.partEnds[part];
            if (rows == target.height) {
                for (int edge = start; edge < end; edge++) this.addEdge(edge, target, 0, rows);
                this.writeRows(target, 0, rows);
            } else {
                this.fillInBands(start, end, rows, target);
            }
            start = end;
        }
        return true;
    }

    private void fillInBands(int start, int end, int rows, Mask target) {
        int bands = ((target.height - 1) / rows) + 1;
        this.sortByFirstBand(start, end, rows, bands, target);
        int activeCount = 0;
        for (int band = 0; band < bands; band++) {
            for (int edge = this.firstEdges[band]; edge >= 0; edge = this.next[edge]) this.active[activeCount++] = edge;
            if (activeCount == 0) continue;
            int top = band * rows;
            int bottom = Math.min(target.height, top + rows);
            int count = 0;
            for (int i = 0; i < activeCount; i++) {
                int edge = this.active[i];
                this.addEdge(edge, target, top, bottom);
                if (this.edges.getBottom(edge) > ((target.y + bottom) << EdgeList.FRACTION_BITS)) this.active[count++] = edge;
            }
            activeCount = count;
            this.writeRows(target, top, bottom);
        }
    }

    private void sortByFirstBand(int start, int end, int rows, int bands, Mask target) {
        if (this.firstEdges.length < bands) this.firstEdges = new int[Math.max(bands, this.firstEdges.length * 2)];
        if (this.next.length < end) {
            this.next = new int[Math.max(end, this.next.length * 2)];
            this.active = new int[this.next.length];
        }
        Arrays.fill(this.firstEdges, 0, bands, -1);
        for (int edge = start; edge < end; edge++) {
            int band = Math.max(0, (this.edges.getTop(edge) >> EdgeList.FRACTION_BITS) - target.y) / rows;
            this.next[edge] = this.firstEdges[band];
            this.firstEdges[band] = edge;
        }
    }

    /**
     * @param top The rows of the band, relative to the mask.
     */
    private void addEdge(int edge, Mask target, int top, int bottom) {
        int[] points = this.edges.points;
        int x = target.x << EdgeList.FRACTION_BITS;
        int y = target.y << EdgeList.FRACTION_BITS;
        this.coverage.add(points[edge * 4] - x, points[(edge * 4) + 1] - y, points[(edge * 4) + 2] - x, points[(edge * 4) + 3] - y, top << EdgeList.FRACTION_BITS, bottom << EdgeList.FRACTION_BITS);
    }

    private void writeRows(Mask target, int top, int bottom) {
        for (int row = top; row < bottom; row++) this.coverage.write(row - top, target.data, row * target.stride);
    }

}
