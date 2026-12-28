package de.keksuccino.persephone.rendering.pixel;

/**
 * Finds places for blocks on a page of the {@link PixelAtlas}. Blocks go from left to right into rows that are as high as their highest block. The space of removed blocks doesn't get used again.
 */
final class PixelAtlasPacker {

    static final int NO_ROOM = -1;

    private final int width;
    private final int height;
    private int rowX;
    private int rowY;
    private int rowHeight;

    PixelAtlasPacker(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /**
     * @return The position for {@link #unpackX(int)} and {@link #unpackY(int)}, or {@link #NO_ROOM}. Smaller blocks can still fit after that.
     */
    int place(int blockWidth, int blockHeight) {
        boolean newRow = blockWidth > (this.width - this.rowX);
        int x = newRow ? 0 : this.rowX;
        int y = newRow ? (this.rowY + this.rowHeight) : this.rowY;
        if ((blockWidth > this.width) || (blockHeight > (this.height - y))) return NO_ROOM;
        this.rowX = x + blockWidth;
        this.rowY = y;
        this.rowHeight = newRow ? blockHeight : Math.max(this.rowHeight, blockHeight);
        return (x << 16) | y;
    }

    static int unpackX(int position) {
        return position >>> 16;
    }

    static int unpackY(int position) {
        return position & 0xFFFF;
    }

}
