package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Fills outlines. Keeps memory for its calculations, so use one object for everything that happens on the same thread.<br><br>
 *
 * It goes through the rows of the shape from top to bottom, and keeps a list of all edges that touch the current row. {@link CoverageRow} calculates the exact area that they cover.
 */
public final class Rasterizer {

    /** Everything farther away than this from the origin gets ignored. */
    private static final int CLIP_LIMIT = 1 << 22;

    private final EdgeList edges = new EdgeList();
    private final CoverageRow coverage = new CoverageRow();
    /** For every row the first edge that starts in it, or -1. {@link #next} has the other ones. */
    private int[] firstEdges = new int[64];
    private int[] next = new int[64];
    /** The edges that touch the current row. */
    private int[] active = new int[64];
    /** The top and bottom of all edges in 1/64 pixels, their X position at the top in pixels, and how much it changes per 1/64 pixel of height. X and Y are relative to the mask. */
    private int[] tops = new int[64];
    private int[] bottoms = new int[64];
    private double[] positions = new double[64];
    private double[] slopes = new double[64];
    /** 1 for edges that go down, -1 for the ones that go up. */
    private int[] directions = new int[64];

    /**
     * Calculates how much of every pixel is inside of an outline. The mask gets the size of the shape, as far as it's inside of the clip rectangle.
     *
     * @param clipLeft Nothing outside of this rectangle gets drawn. What is visible doesn't depend on it. If the mask gets blurred, it has to be larger than the canvas by {@link Blur#getPadding(double)}.
     * @param clipRight The first column that isn't visible anymore, like the bottom.
     * @return False if there is nothing visible. The mask is empty then.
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
        this.coverage.setWidth(target.width);
        this.reserve(target.height, this.edges.count);
        int start = 0;
        for (int part = 0; part < this.edges.partCount; part++) {
            int end = this.edges.partEnds[part];
            if (end > start) this.fillPart(start, end, target);
            start = end;
        }
        return true;
    }

    private void reserve(int rows, int edges) {
        if (this.firstEdges.length < rows) this.firstEdges = new int[Math.max(rows, this.firstEdges.length * 2)];
        if (this.next.length >= edges) return;
        int size = Math.max(edges, this.next.length * 2);
        this.next = new int[size];
        this.active = new int[size];
        this.tops = new int[size];
        this.bottoms = new int[size];
        this.positions = new double[size];
        this.slopes = new double[size];
        this.directions = new int[size];
    }

    /**
     * Sorts the edges by the row where they start, and brings them into the form that the calculation needs.
     */
    private void fillPart(int start, int end, Mask target) {
        Arrays.fill(this.firstEdges, 0, target.height, -1);
        int left = target.x << EdgeList.FRACTION_BITS;
        int top = target.y << EdgeList.FRACTION_BITS;
        int[] points = this.edges.points;
        for (int edge = start; edge < end; edge++) {
            int x0 = points[edge * 4] - left;
            int y0 = points[(edge * 4) + 1] - top;
            int x1 = points[(edge * 4) + 2] - left;
            int y1 = points[(edge * 4) + 3] - top;
            boolean down = y1 > y0;
            this.directions[edge] = down ? 1 : -1;
            this.tops[edge] = down ? y0 : y1;
            this.bottoms[edge] = down ? y1 : y0;
            this.positions[edge] = (down ? x0 : x1) / (double) EdgeList.ONE;
            this.slopes[edge] = (x1 - x0) / ((double) EdgeList.ONE * (y1 - y0));
            int row = Math.max(0, this.tops[edge] >> EdgeList.FRACTION_BITS);
            this.next[edge] = this.firstEdges[row];
            this.firstEdges[row] = edge;
        }
        this.sweep(target);
    }

    private void sweep(Mask target) {
        int activeCount = 0;
        for (int row = 0; row < target.height; row++) {
            for (int edge = this.firstEdges[row]; edge >= 0; edge = this.next[edge]) this.active[activeCount++] = edge;
            if (activeCount == 0) continue;
            activeCount = this.addRow(row << EdgeList.FRACTION_BITS, activeCount);
            this.coverage.write(target.data, row * target.stride);
        }
    }

    /**
     * @return How many edges are left for the next row.
     */
    private int addRow(int rowTop, int activeCount) {
        int rowBottom = rowTop + EdgeList.ONE;
        for (int i = 0; i < activeCount;) {
            int edge = this.active[i];
            int top = this.tops[edge];
            int bottom = this.bottoms[edge];
            int from = Math.max(top, rowTop);
            int to = Math.min(bottom, rowBottom);
            double position = this.positions[edge];
            double slope = this.slopes[edge];
            this.coverage.add(position + ((from - top) * slope), position + ((to - top) * slope), (to - from) * this.directions[edge]);
            if (bottom <= rowBottom) {
                this.active[i] = this.active[--activeCount];
            } else {
                i++;
            }
        }
        return activeCount;
    }

}
