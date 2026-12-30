package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.header.TileGroupHeader;
import de.keksuccino.persephone.media.video.av1.recon.ReconstructionContext;
import de.keksuccino.persephone.media.video.av1.recon.SuperblockReconstructor;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.job.DecoderWorker;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.decoder.job.TiledFrameJob;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * An AV1 frame that gets decoded. {@link DecodingFrame} describes the steps.
 */
final class Av1FrameJob extends TiledFrameJob<Av1Tools> {

    // Kinds of tasks
    private static final int DEBLOCK_ROW = FIRST_FILTER_TASK;
    private static final int FILTER_STRIPE = FIRST_FILTER_TASK + 1;
    private static final int PROJECT_MOTION_FIELD = FIRST_FILTER_TASK + 2;

    final DecodingFrame frame = new DecodingFrame();
    private FrameHeader header;
    private Av1Frame picture;
    private int skippedSteps;
    private final int[] tileColumnStarts = new int[Av1Constants.MAX_TILE_COLS + 1];
    private final int[] tileRowStarts = new int[Av1Constants.MAX_TILE_ROWS + 1];
    /** If the motion field still has to get projected. The parser would do that on its own, but it's faster when another thread is ahead of it. */
    private boolean motionFieldNeeded;
    private int nextDeblockRow;
    private boolean deblocking;

    // Stripes
    private int readyStripes;
    private int nextStripe;
    private int doneStripes;
    private boolean[] stripeDone = new boolean[1];

    Av1FrameJob(@NotNull Av1Decoder decoder, @NotNull RowCommandPool commandPool) {
        super(decoder, commandPool);
    }

    /**
     * Sets the job up for a new frame. The job takes over one reference to the picture and to every reference frame.
     *
     * @param skippedSteps The filters that get left out: a combination of {@link Av1Decoder#DEBLOCKING}, {@link Av1Decoder#CDEF} and {@link Av1Decoder#LOOP_RESTORATION}.
     */
    void start(@NotNull FrameHeader header, @NotNull Av1Frame picture, @Nullable Av1Frame @NotNull [] references, int skippedSteps) {
        this.header = header;
        this.picture = picture;
        this.skippedSteps = skippedSteps;
        this.frame.header = header;
        this.frame.picture = picture;
        System.arraycopy(references, 0, this.frame.references, 0, references.length);
        int size4 = header.sequence.use128x128Superblock ? 32 : 16;
        toSuperblocks(header.miColStarts, header.tileCols, size4, this.tileColumnStarts);
        toSuperblocks(header.miRowStarts, header.tileRows, size4, this.tileRowStarts);
        // Intra prediction needs the superblock above and the one to the right of it. Intra block copy can read much further to the right, see section 6.10.25 of the specification.
        int lag = !header.allowIntrabc ? 2 : (size4 == 32) ? 4 : 6;
        this.begin(picture, this.frame.references, this.tileColumnStarts, header.tileCols, this.tileRowStarts, header.tileRows, lag);
        this.motionFieldNeeded = header.useRefFrameMvs;
        this.nextDeblockRow = 0;
        this.deblocking = false;
        int stripes = (header.frameHeight + 8 + 63) >> 6;
        if (this.stripeDone.length < stripes) this.stripeDone = new boolean[stripes];
        Arrays.fill(this.stripeDone, false);
        this.readyStripes = 0;
        this.nextStripe = 0;
        this.doneStripes = 0;
    }

    private static void toSuperblocks(int[] miStarts, int tiles, int size4, int[] starts) {
        for (int i = 0; i <= tiles; i++) {
            // Only the end of the last tile can be in the middle of a superblock
            starts[i] = (miStarts[i] + size4 - 1) / size4;
        }
    }

    /**
     * Sets the data of the tiles of a tile group. All tiles have to be there before the job gets handed to the threads.
     */
    void setTiles(byte @NotNull [] data, @NotNull TileGroupHeader group) {
        for (int tile = group.tgStart; tile <= group.tgEnd; tile++) {
            this.setTile(tile, data, group.tileOffsets[tile], group.tileSizes[tile]);
        }
    }

    @Override
    @NotNull
    protected Av1Tools getTools(@NotNull DecoderWorker worker) {
        return worker.getTools(Av1Tools.class, Av1Tools::new);
    }

    @Override
    protected void clearTools(@NotNull Av1Tools tools) {
        tools.clearFrame();
    }

    // Preparing

    @Override
    protected boolean canPrepare() {
        if ((this.header.primaryRefFrame != Av1Constants.PRIMARY_REF_NONE) && !this.frame.references[this.header.primaryRefFrame + 1].parsed) return false;
        if (this.header.useRefFrameMvs) {
            for (Av1Frame reference : this.frame.references) {
                if ((reference != null) && !reference.parsed) return false;
            }
        }
        return true;
    }

    @Override
    protected void prepare(@NotNull Av1Tools tools) {
        FrameHeader header = this.header;
        Av1Frame primary = (header.primaryRefFrame == Av1Constants.PRIMARY_REF_NONE) ? null : this.frame.references[header.primaryRefFrame + 1];
        this.frame.previousSegmentIds = null;
        if (primary == null) {
            this.frame.cdfs.setDefaults(header.baseQIdx);
        } else {
            this.frame.cdfs.copyFrom(primary.cdfs);
            boolean sameSize = (primary.header != null) && (primary.header.miCols == header.miCols) && (primary.header.miRows == header.miRows);
            if (header.segmentationEnabled && primary.hasSegmentIds && sameSize) this.frame.previousSegmentIds = primary.segmentIds;
        }
        this.prepareSegmentIds();
        this.frame.prepare();
    }

    /**
     * Prepares the segment ids of the frame. A segment id is a number from 0 to 7 that every block has. The frame header can set other values for every segment, for
     * example another quantizer.<br>
     * If the header has {@code segmentation_update_map}, the tiles contain the ids. Otherwise, they get copied from the primary reference frame (step 7 in section 7.4 of
     * the specification). If that frame has no ids or another size, all of them are 0, like in frames without segmentation.
     */
    private void prepareSegmentIds() {
        if (!this.header.segmentationEnabled) return;
        int size = this.header.miRows * this.header.miCols;
        if (this.picture.segmentIds.length < size) this.picture.segmentIds = new byte[size];
        if (this.header.segmentationUpdateMap) {
            this.picture.hasSegmentIds = true;
        } else if (this.frame.previousSegmentIds != null) {
            System.arraycopy(this.frame.previousSegmentIds, 0, this.picture.segmentIds, 0, size);
            this.picture.hasSegmentIds = true;
        }
    }

    // Parsing

    @Override
    protected void startTile(@NotNull Av1Tools tools, int tileRow, int tileColumn, byte @NotNull [] data, int offset, int size) {
        tools.parser.startTile(this.frame, tileRow, tileColumn, data, offset, size);
    }

    @Override
    protected void parseRow(@NotNull Av1Tools tools, @NotNull RowCommands commands) {
        tools.parser.parseRow(commands);
    }

    @Override
    protected void endTile(@NotNull Av1Tools tools, int tileRow, int tileColumn) {
        int tile = (tileRow * this.header.tileCols) + tileColumn;
        if (tile == this.header.contextUpdateTileId) this.picture.cdfs.saveFrom(this.header.disableFrameEndUpdateCdf ? this.frame.cdfs : tools.parser.cdfs);
    }

    private void projectMotionField() {
        // The parser needs the first row right away, so it does that one itself
        for (int row = 1; row < this.frame.rows64; row++) {
            this.frame.motionField.ensureRow(row);
        }
    }

    // Reconstruction

    @Override
    protected void startRow(@NotNull Av1Tools tools, int row, int tileRow) {
        ReconstructionContext context = tools.getReconstruction(this.header.sequence.bitDepth);
        context.setFrame(this.frame, this.picture);
        context.superblockMiRow = row * this.frame.superblockSize4;
        context.tileMiRowEnd = this.header.miRowStarts[tileRow + 1];
    }

    @Override
    protected void reconstruct(@NotNull Av1Tools tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index) {
        ReconstructionContext context = tools.getReconstruction(this.header.sequence.bitDepth);
        context.superblockMiCol = column * this.frame.superblockSize4;
        context.tileMiColStart = this.header.miColStarts[tileColumn];
        context.tileMiColEnd = this.header.miColStarts[tileColumn + 1];
        SuperblockReconstructor.reconstruct(context, commands, index);
    }

    @Override
    protected void endRow(@NotNull Av1Tools tools, int row) {
        if (!this.skips(Av1Decoder.DEBLOCKING)) tools.getFilters(this.header.sequence.bitDepth).deblock.filterVerticalEdges(this.frame, row);
    }

    // Loop filters

    private boolean skips(int step) {
        return (this.skippedSteps & step) != 0;
    }

    @Override
    protected boolean pickFilter(@NotNull DecoderWorker worker) {
        if (this.motionFieldNeeded) {
            this.motionFieldNeeded = false;
            return this.assign(worker, PROJECT_MOTION_FIELD, 0);
        }
        if (this.nextStripe < this.readyStripes) return this.assign(worker, FILTER_STRIPE, this.nextStripe++);
        if (!this.deblocking && (this.nextDeblockRow < this.reconstruction.getRows()) && this.reconstruction.isRowDone(this.nextDeblockRow)) {
            this.deblocking = true;
            return this.assign(worker, DEBLOCK_ROW, this.nextDeblockRow);
        }
        return false;
    }

    @Override
    protected void runFilter(@NotNull Av1Tools tools, int task, int index) {
        switch (task) {
            case PROJECT_MOTION_FIELD -> this.projectMotionField();
            case DEBLOCK_ROW -> this.deblockRow(tools.getFilters(this.header.sequence.bitDepth), index);
            default -> this.filterStripe(tools.getFilters(this.header.sequence.bitDepth), index);
        }
    }

    private void deblockRow(Av1Filters filters, int row) {
        if (!this.skips(Av1Decoder.DEBLOCKING)) filters.deblock.filterHorizontalEdges(this.frame, row);
        if (this.skips(Av1Decoder.CDEF) && this.skips(Av1Decoder.LOOP_RESTORATION)) return;
        int rows64PerRow = this.frame.superblockSize4 >> 4;
        for (int stripe = row * rows64PerRow; stripe < Math.min(this.frame.rows64, (row + 1) * rows64PerRow); stripe++) {
            this.frame.boundaries.save(this.frame, stripe, filters.superResolution);
        }
    }

    private void filterStripe(Av1Filters filters, int stripe) {
        if (!this.skips(Av1Decoder.CDEF)) filters.cdef.filterStripe(this.frame, stripe);
        if (this.header.useSuperres) filters.superResolution.upscaleStripe(this.frame, stripe);
        if (!this.skips(Av1Decoder.LOOP_RESTORATION) && this.header.usesLr) filters.restoration.filterStripe(this.frame, stripe);
    }

    @Override
    protected void finishFilter(int task, int index) {
        if (task == DEBLOCK_ROW) {
            this.deblocking = false;
            this.nextDeblockRow = index + 1;
            this.readyStripes = (this.nextDeblockRow == this.reconstruction.getRows()) ? this.frame.stripes : (this.nextDeblockRow * (this.frame.superblockSize4 >> 4));
        } else if (task == FILTER_STRIPE) {
            this.stripeDone[index] = true;
            int before = this.doneStripes;
            while ((this.doneStripes < this.frame.stripes) && this.stripeDone[this.doneStripes]) this.doneStripes++;
            if (this.doneStripes != before) this.setFinishedRows((this.doneStripes == this.frame.stripes) ? VideoFrame.ALL_ROWS : ((this.doneStripes * 64) - 8));
        }
    }

    @Override
    protected boolean isFiltered() {
        return this.doneStripes == this.frame.stripes;
    }

    @Override
    protected void releaseAll() {
        super.releaseAll();
        this.frame.inter.clearPictures();
        this.frame.previousSegmentIds = null;
        this.frame.picture = null;
        this.picture = null;
    }

}
