package de.keksuccino.persephone.media.video.vp9.frame;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The positions of the tiles in the picture and of their data in the packet (the decode_tiles syntax in section 6.4 of the specification). Tiles consist of whole superblocks.
 */
@ApiStatus.Internal
public final class TileData {

    public int columns;
    public int rows;
    /** The first superblock column of every tile column, and the end of the last one. */
    public final int[] columnStarts = new int[Vp9Constants.MAX_TILE_COLS + 1];
    /** The same for the tile rows. Some of them can be empty, and still have data. */
    public final int[] rowStarts = new int[Vp9Constants.MAX_TILE_ROWS + 1];
    public byte[] data;
    // At tile row * columns + tile column
    private int[] offsets = new int[Vp9Constants.MAX_TILE_ROWS];
    private int[] sizes = new int[Vp9Constants.MAX_TILE_ROWS];

    /**
     * Calculates the positions of the tiles in the picture.
     */
    public void start(@NotNull FrameHeader header) {
        this.columns = 1 << header.tileColsLog2;
        this.rows = 1 << header.tileRowsLog2;
        split(header.sb64Cols, header.tileColsLog2, this.columnStarts);
        split(header.sb64Rows, header.tileRowsLog2, this.rowStarts);
    }

    /**
     * Finds the data of the tiles.
     *
     * @param offset Index of the first byte after the compressed header.
     * @param end Index of the first byte after the frame.
     */
    public void parse(byte @NotNull [] data, int offset, int end) throws VideoFormatException {
        int tiles = this.columns * this.rows;
        if (this.offsets.length < tiles) {
            this.offsets = new int[tiles];
            this.sizes = new int[tiles];
        }
        this.data = data;
        for (int tile = 0; tile < tiles; tile++) {
            // The last tile gets everything that is left
            long size = end - offset;
            if (tile < (tiles - 1)) {
                if (size < 4) throw new VideoFormatException(Problem.BROKEN_DATA, "VP9 frame has missing tiles");
                size = ((data[offset] & 0xFFL) << 24) | ((data[offset + 1] & 0xFF) << 16) | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
                offset += 4;
            }
            if ((size == 0) || (size > (end - offset))) throw new VideoFormatException(Problem.BROKEN_DATA, "VP9 tile has an invalid size");
            this.offsets[tile] = offset;
            this.sizes[tile] = (int) size;
            offset += (int) size;
        }
    }

    /** get_tile_offset. */
    private static void split(int superblocks, int tilesLog2, int[] starts) {
        for (int i = 0; i <= (1 << tilesLog2); i++) {
            starts[i] = (i * superblocks) >> tilesLog2;
        }
    }

    public int getOffset(int row, int column) {
        return this.offsets[(row * this.columns) + column];
    }

    public int getSize(int row, int column) {
        return this.sizes[(row * this.columns) + column];
    }

}
