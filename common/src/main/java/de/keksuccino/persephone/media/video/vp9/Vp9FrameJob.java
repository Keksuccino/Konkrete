package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.job.DecoderWorker;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.decoder.job.TiledFrameJob;
import de.keksuccino.persephone.media.video.vp9.filter.LoopFilter;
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
 * A VP9 frame that gets decoded. The {@link de.keksuccino.persephone.media.video.vp9 doc of the package} explains the steps.<br><br>
 *
 * What the base class calls a tile is a whole tile column in here, because a tile needs information about the blocks in the tile above it. So there is one parsing task per tile column, and the tile
 * row is always 0. {@link #setTile} never gets called, {@link de.keksuccino.persephone.media.video.vp9.parse.TileParser} finds the data of the tiles in {@link DecodingFrame#tiles}.
 */
final class Vp9FrameJob extends TiledFrameJob<Vp9Tools> {

    /**
     * How many superblocks the reconstruction of a row stays behind the row above. The loop filter of a superblock needs the one above right already filtered, and every superblock gets filtered
     * together with the reconstruction of the one after it.
     */
    private static final int LAG = 2;
    /**
     * How many luma rows at the end of a superblock row can still change when the loop filter gets to the row below, so other frames must not read them yet. The filter changes up to 7 rows of pixels
     * in every plane, and a chroma row can be as high as 2 luma rows.
     */
    private static final int UNFINISHED_ROWS = 16;

    final DecodingFrame frame = new DecodingFrame();
    /** The start and the end of the only tile row, in superblocks. */
    private final int[] tileRowStarts = new int[2];

    Vp9FrameJob(@NotNull Vp9Decoder decoder, @NotNull RowCommandPool commandPool) {
        super(decoder, commandPool);
    }

    /**
     * Sets the job up for a new frame. After it, these steps have to follow in this order:
     * <ol>
     *     <li>Set {@link DecodingFrame#parseOnly} and {@link DecodingFrame#skipLoopFilter}. Nothing resets them, so they still have the values of an older frame.</li>
     *     <li>Call {@link #setData}.</li>
     *     <li>Pass {@link #frame} to {@link de.keksuccino.persephone.media.video.vp9.frame.FrameHistory#advance}.</li>
     *     <li>Pass the job to {@link Vp9Decoder#startJob}, or to {@link Vp9Decoder#discardJob} if one of the steps failed. Otherwise, the frames after it wait for its results forever.</li>
     * </ol>
     *
     * @param picture Gets the pixels. The job takes over one reference to it.
     * @param references The reference frames, with {@link Vp9Constants#LAST_FRAME} to {@link Vp9Constants#ALTREF_FRAME} as index. All entries are NULL for intra frames. The array gets copied, and the
     * job takes over one reference to every frame in it.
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
     * Finds the tiles in the data of the frame. Needs {@link #start} first.
     *
     * @param data The array with the whole packet. It doesn't get copied, so it must not change until the job is over.
     * @param end Index of the first byte after the frame.
     * @throws VideoFormatException If the sizes of the tiles don't fit to the data. The job has to get discarded then.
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
        tools.clearFrame();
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
        tools.getReconstruction(this.frame.header.format.bitDepth()).startRow(this.frame, row);
    }

    @Override
    protected void reconstruct(@NotNull Vp9Tools tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index) {
        if (this.frame.parseOnly) return;
        int bitDepth = this.frame.header.format.bitDepth();
        ReconstructionContext context = tools.getReconstruction(bitDepth);
        context.superblockMiCol = column * 8;
        context.tileMiColStart = this.frame.tiles.columnStarts[tileColumn] * 8;
        SuperblockReconstructor.reconstruct(context, commands, index);
        if (!this.frame.loopFilter.isEnabled()) return;
        // Intra prediction doesn't need the superblock before anymore, and its pixels are still in the caches of the CPU
        LoopFilter loopFilter = tools.getLoopFilter(bitDepth);
        if (column > 0) loopFilter.filter(this.frame, row, column - 1);
        // The row below may go on right after this, so the last superblock can't wait any longer
        if ((column + 1) == this.frame.header.sb64Cols) loopFilter.filter(this.frame, row, column);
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
