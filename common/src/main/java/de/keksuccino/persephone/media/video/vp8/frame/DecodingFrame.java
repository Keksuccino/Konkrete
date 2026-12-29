package de.keksuccino.persephone.media.video.vp8.frame;

import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.header.EntropyProbabilities;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Everything that belongs to a frame while it gets decoded. The objects get reused for later frames, because they hold large arrays.<br><br>
 *
 * Decoding has two steps, which overlap each other and run on several threads:
 * <ol>
 *     <li>Parsing: one thread reads the symbols and writes {@link de.keksuccino.persephone.media.video.decoder.job.RowCommands}.</li>
 *     <li>Reconstruction: predicts macroblocks, adds residuals and runs the loop filter, one row of macroblocks per thread. Threads synchronize for groups of {@link #GROUP_SIZE} macroblocks. The
 *     loop filter stays one group behind, because intra prediction needs unfiltered pixels.</li>
 * </ol>
 */
@ApiStatus.Internal
public final class DecodingFrame {

    /** Base 2 logarithm of {@link #GROUP_SIZE}. */
    public static final int GROUP_SHIFT = 3;
    /** Number of neighbor macroblocks that are one "superblock" for {@link de.keksuccino.persephone.media.video.decoder.job.TiledFrameJob}. */
    public static final int GROUP_SIZE = 1 << GROUP_SHIFT;
    /** Index in {@link #references} for the frame whose segment map this frame uses. */
    public static final int SEGMENT_MAP = Vp8Constants.INTRA_FRAME;

    // Pixels outside of the frame for intra prediction
    private static final byte ABOVE_FRAME = 127;
    public static final byte LEFT_OF_FRAME = (byte) 129;

    public FrameHeader header;
    /** The frame that gets decoded. */
    public Vp8Frame picture;
    /** The reference frames, with the reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 3), and the one at {@link #SEGMENT_MAP}. Unused entries are NULL. */
    public final Vp8Frame[] references = new Vp8Frame[Vp8Constants.REFERENCE_FRAMES];
    @NotNull
    public final EntropyProbabilities probabilities = new EntropyProbabilities();
    /** The decoder of the first partition, right behind the frame header. */
    @NotNull
    public BoolDecoder modes = new BoolDecoder();
    /** The decoders of the token partitions. */
    public final BoolDecoder @NotNull [] partitions = new BoolDecoder[Vp8Constants.MAX_TOKEN_PARTITIONS];
    /** If the loop filter runs. */
    public boolean filtered;

    /** What the loop filter needs to know about every macroblock, row by row: level &lt;&lt; 1 | 1 if it also filters the edges inside. Only valid with {@link #filtered}. */
    public byte[] filterInfo = new byte[0];

    /**
     * The row of pixels above every row of macroblocks, like it was before the loop filter changed it. Intra prediction needs those pixels, but the row above already gets filtered in the
     * meantime. The pixels outside of the frame that intra prediction uses are there too: one on the left, 4 on the right, and everything above the frame.
     * Read it through {@link #aboveOffset(int, int)}.
     */
    public final byte[][] aboveLines = {new byte[0], new byte[0], new byte[0]};
    private final int[] aboveStrides = new int[3];

    /**
     * Sets up the frame for decoding, after {@link #header} and {@link #picture} got set.
     */
    public void prepare() {
        int macroblocks = this.header.mbRows * this.header.mbCols;
        if (this.filterInfo.length < macroblocks) this.filterInfo = new byte[macroblocks];
        if (this.header.updateSegmentMap) this.picture.prepareSegmentIds(macroblocks);
        for (int plane = 0; plane < 3; plane++) {
            int stride = this.picture.strides[plane];
            this.aboveStrides[plane] = stride;
            int length = this.header.mbRows * stride;
            if (this.aboveLines[plane].length < length) this.aboveLines[plane] = new byte[length];
            byte[] lines = this.aboveLines[plane];
            Arrays.fill(lines, 0, stride, ABOVE_FRAME);
            for (int row = 1; row < this.header.mbRows; row++) lines[this.aboveOffset(plane, row) - 1] = LEFT_OF_FRAME;
        }
    }

    /**
     * Index of the first pixel above a row of macroblocks in {@link #aboveLines}.
     */
    public int aboveOffset(int plane, int mbRow) {
        return (mbRow * this.aboveStrides[plane]) + Vp8Frame.ORIGIN;
    }

    /**
     * The segment map of the frame if it updates the map, otherwise the one it takes over. NULL if all segment ids are 0.
     */
    public byte @Nullable [] getSegmentIds() {
        Vp8Frame source = this.header.updateSegmentMap ? this.picture : this.references[SEGMENT_MAP];
        return (source != null) ? source.segmentIds : null;
    }

}
