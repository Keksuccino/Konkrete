package de.keksuccino.persephone.media.video.vp8;

import de.keksuccino.persephone.media.video.decoder.job.DecoderWorker;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.decoder.job.TiledFrameJob;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp8.recon.MacroblockReconstructor;
import org.jetbrains.annotations.NotNull;

/**
 * A VP8 frame that gets decoded. {@link DecodingFrame} describes the steps. The "tile" is the whole frame, and the superblocks are groups of macroblocks.
 */
final class Vp8FrameJob extends TiledFrameJob<Vp8Tools> {

    /**
     * How many groups the reconstruction of a row stays behind the row above. Intra prediction needs the first macroblock of the next group above. The loop filter needs it too, already
     * filtered, and that happens together with the reconstruction of the group after it.
     */
    private static final int LAG = 2;
    /** The filter for the next row of macroblocks changes up to 3 rows of pixels in every plane, and a chroma row is as high as 2 luma rows. */
    private static final int UNFINISHED_ROWS = 6;

    final DecodingFrame frame = new DecodingFrame();
    private final int[] tileColumnStarts = new int[2];
    private final int[] tileRowStarts = new int[2];

    Vp8FrameJob(@NotNull Vp8Decoder decoder, @NotNull RowCommandPool commandPool) {
        super(decoder, commandPool);
    }

    /**
     * Sets the job up for a new frame. All of these fields of {@link #frame} have to get set first. The job can come from an older frame, and most of the fields still have its values then, so nobody
     * notices a forgotten one:
     * <ul>
     *     <li>{@link DecodingFrame#header}, {@link DecodingFrame#picture} and {@link DecodingFrame#filtered}.</li>
     *     <li>{@link DecodingFrame#probabilities} with the ones that are valid after the header of this frame.</li>
     *     <li>{@link DecodingFrame#modes} with the decoder that read this header, so it stands right behind it.</li>
     *     <li>{@link DecodingFrame#references} with everything that the frame needs. They are all NULL after the frame before.</li>
     * </ul>
     * The job takes over one reference to the picture and to every reference frame.
     *
     * @param data The whole array with the packet, because the header has the positions of the partitions in there.
     */
    void start(byte @NotNull [] data) {
        FrameHeader header = this.frame.header;
        this.tileColumnStarts[1] = (header.mbCols + DecodingFrame.GROUP_SIZE - 1) >> DecodingFrame.GROUP_SHIFT;
        this.tileRowStarts[1] = header.mbRows;
        this.begin(this.frame.picture, this.frame.references, this.tileColumnStarts, 1, this.tileRowStarts, 1, LAG);
        // The header knows where the partitions are
        this.setTile(0, data, 0, data.length);
    }

    @Override
    @NotNull
    protected Vp8Tools getTools(@NotNull DecoderWorker worker) {
        return worker.getTools(Vp8Tools.class, Vp8Tools::new);
    }

    @Override
    protected void clearTools(@NotNull Vp8Tools tools) {
        tools.parser.clearFrame();
        tools.reconstruction.clearFrame();
        tools.filter.clearFrame();
    }

    // Preparing

    @Override
    protected boolean canPrepare() {
        // The probabilities are all in the headers, so the segment map is the only thing that can be missing
        Vp8Frame segmentMap = this.frame.references[DecodingFrame.SEGMENT_MAP];
        return (segmentMap == null) || segmentMap.parsed;
    }

    @Override
    protected void prepare(@NotNull Vp8Tools tools) {
        this.frame.prepare();
    }

    // Parsing

    @Override
    protected void startTile(@NotNull Vp8Tools tools, int tileRow, int tileColumn, byte @NotNull [] data, int offset, int size) {
        tools.parser.startFrame(this.frame, data);
    }

    @Override
    protected void parseRow(@NotNull Vp8Tools tools, @NotNull RowCommands commands) {
        tools.parser.parseRow(commands);
    }

    // Reconstruction and loop filter

    @Override
    protected void startRow(@NotNull Vp8Tools tools, int row, int tileRow) {
        tools.reconstruction.frame = this.frame;
        tools.reconstruction.picture = this.frame.picture;
        if (this.frame.filtered) tools.filter.startFrame(this.frame.picture, this.frame.header.keyFrame, this.frame.header.simpleFilter, this.frame.header.sharpness);
    }

    @Override
    protected void reconstruct(@NotNull Vp8Tools tools, int row, int column, int tileColumn, @NotNull RowCommands commands, int index) {
        MacroblockReconstructor.reconstruct(tools.reconstruction, commands, row, column);
        if (!this.frame.filtered) return;
        // The group before isn't needed anymore for intra prediction
        if (column > 0) this.filterGroup(tools, row, column - 1);
        if ((column + 1) == this.tileColumnStarts[1]) this.filterGroup(tools, row, column);
    }

    private void filterGroup(Vp8Tools tools, int row, int group) {
        int mbCols = this.frame.header.mbCols;
        int firstCol = group << DecodingFrame.GROUP_SHIFT;
        for (int mbCol = firstCol; mbCol < Math.min(mbCols, firstCol + DecodingFrame.GROUP_SIZE); mbCol++) {
            int info = this.frame.filterInfo[(row * mbCols) + mbCol];
            int level = info >> 1;
            if (level != 0) tools.filter.filter(row, mbCol, level, (info & 1) != 0);
        }
    }

    @Override
    protected void finishRow(int row) {
        this.publishRows(16, this.frame.filtered ? UNFINISHED_ROWS : 0);
    }

    @Override
    protected void releaseAll() {
        super.releaseAll();
        this.frame.picture = null;
    }

}
