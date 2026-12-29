package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.job.DecoderWorker;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.decoder.job.TiledFrameJob;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.TileData;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.recon.ReconstructionContext;
import de.keksuccino.persephone.media.video.vp9.recon.SuperblockReconstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.UnknownNullability;

/**
 * A VP9 frame that gets decoded. The tiles of the base class are whole tile columns, because the tiles below each other depend on each other.
 */
final class Vp9FrameJob extends TiledFrameJob<Vp9Tools> {

    /**
     * How many superblocks the reconstruction of a row stays behind the row above. The loop filter of a superblock needs the one above right already filtered, and every superblock gets filtered
     * together with the reconstruction of the one after it.
     */
    private static final int LAG = 2;
    /** The filter for the next superblock row changes up to 7 rows of pixels in every plane, and a chroma row is as high as 2 luma rows. */
    private static final int UNFINISHED_ROWS = 16;

    final DecodingFrame frame = new DecodingFrame();
    private final int[] tileRowStarts = new int[2];

    Vp9FrameJob(@NotNull Vp9Decoder decoder, @NotNull RowCommandPool commandPool) {
        super(decoder, commandPool);
    }

    /**
     * Sets the job up for a new frame. The job takes over one reference to the picture and to every reference frame. {@link #setData} has to follow, and the states of the frame have to get set.
     */
    void start(@NotNull FrameHeader header, @NotNull Vp9Frame picture, @Nullable Vp9Frame @NotNull [] references) {
        this.frame.header = header;
        this.frame.picture = picture;
        System.arraycopy(references, 0, this.frame.references, 0, references.length);
        TileData tiles = this.frame.tiles;
        tiles.start(header);
        this.tileRowStarts[1] = header.sb64Rows;
        this.begin(picture, this.frame.references, tiles.columnStarts, tiles.columns, this.tileRowStarts, 1, LAG);
    }

    /**
     * @param end Index of the first byte after the frame.
     */
    void setData(byte @NotNull [] data, int end) throws VideoFormatException {
        this.frame.tiles.parse(data, this.frame.header.compressedHeaderOffset + this.frame.header.compressedHeaderSize, end);
    }

    @Override
    @NotNull
    protected Vp9Tools getTools(@NotNull DecoderWorker worker) {
        return worker.getTools(Vp9Tools.class, Vp9Tools::new);
    }

    @Override
    protected void clearTools(@NotNull Vp9Tools tools) {
        tools.parser.clearFrame();
        tools.reconstruction.clearFrame();
    }

    // Preparing

    @Override
    protected boolean canPrepare() {
        if (this.frame.isWaiting()) return false;
        if (!this.frame.hasFailedState()) return true;
        this.cancel();
        return false;
    }

    @Override
    protected void prepare(@NotNull Vp9Tools tools) {
        this.frame.prepare(tools.parser.decoder);
    }

    // Parsing

    @Override
    protected void startTile(@NotNull Vp9Tools tools, int tileRow, int tileColumn, byte @UnknownNullability [] data, int offset, int size) {
        tools.parser.startTileColumn(this.frame, tileColumn);
    }

    @Override
    protected void parseRow(@NotNull Vp9Tools tools, @NotNull RowCommands commands) {
        tools.parser.parseRow(commands);
    }

    @Override
    protected void endTile(@NotNull Vp9Tools tools, int tileRow, int tileColumn) {
        tools.parser.endTileColumn();
    }

    @Override
    protected void endParsing(@NotNull Vp9Tools tools) {
        this.frame.finishParsing();
    }

    // Reconstruction and loop filter

    @Override
    protected void startRow(@NotNull Vp9Tools tools, int row, int tileRow) {
        ReconstructionContext context = tools.reconstruction;
        context.frame = this.frame;
        context.picture = this.frame.picture;
        context.superblockMiRow = row * 8;
    }

    @Override
    protected void reconstruct(@NotNull Vp9Tools tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index) {
        if (this.frame.parseOnly) return;
        ReconstructionContext context = tools.reconstruction;
        context.superblockMiCol = column * 8;
        context.tileMiColStart = this.frame.tiles.columnStarts[tileColumn] * 8;
        SuperblockReconstructor.reconstruct(context, commands, index);
        if (!this.frame.loopFilter.isEnabled()) return;
        // Intra prediction doesn't need the superblock before anymore, and its pixels are still in the caches of the CPU
        if (column > 0) tools.loopFilter.filter(this.frame, row, column - 1);
        // The row below may go on right after this, so the last superblock can't wait any longer
        if ((column + 1) == this.frame.header.sb64Cols) tools.loopFilter.filter(this.frame, row, column);
    }

    @Override
    protected void finishRow(int row) {
        this.publishRows(64, this.frame.loopFilter.isEnabled() ? UNFINISHED_ROWS : 0);
    }

    @Override
    protected void releaseAll() {
        super.releaseAll();
        this.frame.release();
    }

}
