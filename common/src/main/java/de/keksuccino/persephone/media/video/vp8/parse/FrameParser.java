package de.keksuccino.persephone.media.video.vp8.parse;

import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp8.Vp8Constants;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Parses the macroblocks of a frame and writes them into the command stream, in the format of {@link MacroblockCommands}. One object per thread.
 */
public final class FrameParser {

    /** Rows below a macroblock that the filters for motion vectors read: 4 rows in every plane, and a chroma row is as high as 2 luma rows. */
    private static final int FILTER_ROWS = 8;

    private final ModeParser modes = new ModeParser();
    private final TokenParser tokens = new TokenParser();
    private final Quantizers quantizers = new Quantizers();

    private DecodingFrame frame;
    private FrameHeader header;
    private int mbRow;

    /**
     * Has to get called before the first row of a frame.
     */
    public void startFrame(@NotNull DecodingFrame frame, byte @NotNull [] data) {
        this.frame = frame;
        this.header = frame.header;
        this.mbRow = 0;
        this.modes.startFrame(this.header, frame.modes, frame.probabilities, frame.getSegmentIds());
        this.tokens.startFrame(frame);
        this.quantizers.startFrame(this.header);
        for (int i = 0; i < this.header.partitions; i++) {
            if (frame.partitions[i] == null) frame.partitions[i] = new BoolDecoder();
            frame.partitions[i].start(data, this.header.partitionOffsets[i], this.header.partitionSizes[i]);
        }
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.header = null;
        this.modes.clearFrame();
    }

    /**
     * Parses the next row of macroblocks.
     */
    public void parseRow(@NotNull RowCommands output) {
        int mbCols = this.header.mbCols;
        int groups = (mbCols + DecodingFrame.GROUP_SIZE - 1) >> DecodingFrame.GROUP_SHIFT;
        output.start(groups);
        this.modes.startRow(this.mbRow);
        this.tokens.startRow();
        BoolDecoder partition = this.frame.partitions[this.mbRow & (this.header.partitions - 1)];
        for (int group = 0; group < groups; group++) {
            output.superblockStarts[group] = output.size;
            int firstCol = group << DecodingFrame.GROUP_SHIFT;
            for (int mbCol = firstCol; mbCol < Math.min(mbCols, firstCol + DecodingFrame.GROUP_SIZE); mbCol++) {
                this.parseMacroblock(output, partition, mbCol, group);
            }
        }
        output.superblockStarts[groups] = output.size;
        this.mbRow++;
    }

    private void parseMacroblock(RowCommands output, BoolDecoder partition, int mbCol, int group) {
        ModeParser modes = this.modes;
        modes.parse(mbCol);
        output.ensure(MacroblockCommands.MAX_INTS);
        int headerPosition = output.size++;
        boolean intra = modes.reference == Vp8Constants.INTRA_FRAME;
        int commandHeader = intra ? writeIntraModes(output, modes) : this.writeMotionVectors(output, modes, group);
        boolean hasSubblocks = (modes.yMode == Vp8Constants.B_PRED) || (modes.yMode == Vp8Constants.SPLIT_MV);
        boolean innerEdges = hasSubblocks;
        if (modes.skip) {
            this.tokens.skip(mbCol, !hasSubblocks);
        } else {
            int blocksPosition = output.size;
            this.tokens.read(partition, mbCol, !hasSubblocks, this.quantizers.values, modes.segmentId * Quantizers.SEGMENT_SIZE, output.data, blocksPosition + 1);
            innerEdges |= this.tokens.hasTokens;
            if (this.tokens.blocks != 0) {
                commandHeader |= MacroblockCommands.HEADER_COEFFICIENTS;
                output.data[blocksPosition] = this.tokens.blocks;
                output.size = this.tokens.end;
            }
        }
        output.data[headerPosition] = commandHeader;
        if (this.frame.filtered) {
            int level = this.header.filterLevels[FrameHeader.filterLevelIndex(modes.segmentId, modes.reference, modes.yMode)];
            this.frame.filterInfo[(this.mbRow * this.header.mbCols) + mbCol] = (byte) ((level << 1) | (innerEdges ? 1 : 0));
        }
    }

    /**
     * Writes the modes of the subblocks if there are any.
     *
     * @return The header of the macroblock.
     */
    private static int writeIntraModes(RowCommands output, ModeParser modes) {
        if (modes.yMode == Vp8Constants.B_PRED) {
            output.data[output.size++] = (int) modes.subblockModes;
            output.data[output.size++] = (int) (modes.subblockModes >>> 32);
        }
        return modes.yMode | (modes.uvMode << MacroblockCommands.HEADER_CHROMA_MODE_SHIFT);
    }

    /**
     * Writes the motion vectors, and makes the group wait for the rows of the reference frame that they need.
     *
     * @return The header of the macroblock.
     */
    private int writeMotionVectors(RowCommands output, ModeParser modes, int group) {
        int[] mvs = modes.getMotionVectors().mvs;
        int mode = MacroblockCommands.MV_PER_MACROBLOCK;
        int count = 1;
        // The distance between two motion vectors in every direction
        int step = 0;
        if (modes.yMode == Vp8Constants.SPLIT_MV) {
            boolean subblocks = modes.getMotionVectors().split == Vp8Constants.SPLIT_16;
            mode = subblocks ? MacroblockCommands.MV_PER_SUBBLOCK : MacroblockCommands.MV_PER_QUARTER;
            count = subblocks ? 4 : 2;
            step = subblocks ? 1 : 2;
        }
        int lowestMvRow = Integer.MIN_VALUE;
        int fractions = 0;
        for (int y = 0; y < count; y++) {
            for (int x = 0; x < count; x++) {
                int mv = mvs[((y * 4) + x) * step];
                output.data[output.size++] = mv;
                lowestMvRow = Math.max(lowestMvRow, MacroblockCommands.mvRow(mv));
                fractions |= MacroblockCommands.mvRow(mv);
            }
        }
        // Whole pixels in both luma and chroma don't need a filter. But the chroma planes use averages of the motion vectors of subblocks, which can have a fraction anyway
        boolean filtered = ((fractions & 7) != 0) || (mode == MacroblockCommands.MV_PER_SUBBLOCK);
        this.requireRows(output, group, modes.reference, ((this.mbRow + 1) << 4) + (lowestMvRow >> 2) + (filtered ? FILTER_ROWS : 0));
        return mode | (modes.reference << MacroblockCommands.HEADER_REFERENCE_SHIFT);
    }

    /**
     * @param rows How many rows of luma pixels of the reference frame a prediction needs, can be outside of the frame.
     */
    private void requireRows(RowCommands output, int group, int reference, int rows) {
        // Rows above the frame are copies of the first one, which is part of the first two luma rows for chroma
        rows = Math.max(2, Math.min(this.header.mbRows << 4, rows));
        int index = (group * RowCommands.REFERENCES) + reference;
        if (output.requiredRows[index] < rows) output.requiredRows[index] = rows;
    }

}
