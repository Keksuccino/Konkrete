package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.decoder.job.RowCommands;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.Vp9Tables;
import de.keksuccino.persephone.media.video.vp9.entropy.IntraFrameProbabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.Probabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolCounts;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolTrees;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.frame.TileData;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the symbols of the tiles, superblock row by superblock row (section 6.4 of the specification). A parser gets reused for other frames.<br>
 * It works on a whole tile column. Unlike the tiles next to each other, the ones below each other depend on each other: the contexts and motion vector predictions go over the edges between them.<br>
 * This class goes through the partitions and reads what all blocks have in common. The other parsers of this package read the rest of the block, all of them share one {@link Block} object.
 */
public final class TileParser {

    /** The largest number of ints that a block has without its transform blocks. */
    private static final int MAX_BLOCK_INTS = 16;
    private static final int[] TX_PROBABILITIES = {0, Probabilities.TX_8X8, Probabilities.TX_16X16, Probabilities.TX_32X32};
    private static final int[] TX_COUNTS = {0, SymbolCounts.TX_8X8, SymbolCounts.TX_16X16, SymbolCounts.TX_32X32};

    /** Reads the data for all parsers of a tile. It's only public because the compressed header of a frame gets read with it too, which happens before any tile. */
    @NotNull
    public final BoolDecoder decoder = new BoolDecoder();
    /** The symbols of the tile column. */
    private final SymbolCounts symbolCounts = new SymbolCounts();
    private final int[] counts = this.symbolCounts.values;

    private final Block block = new Block();
    private final BlockContexts contexts = new BlockContexts();
    private final ReferenceRows referenceRows = new ReferenceRows();
    private final SegmentIdParser segmentIds = new SegmentIdParser(this.decoder, this.block, this.contexts);
    private final IntraModeParser intraModes = new IntraModeParser(this.decoder, this.block, this.contexts, this.symbolCounts);
    private final InterModeParser interModes = new InterModeParser(this.decoder, this.block, this.contexts, this.symbolCounts);
    private final ResidualParser residual = new ResidualParser(this.decoder, this.contexts, this.symbolCounts);

    private DecodingFrame frame;
    private FrameHeader header;
    private byte[] probabilities;
    private byte[] partitionProbabilities;
    private int partitionOffset;
    /** See {@link Vp9Tables#getMaxChromaTxSizes}. */
    private byte[] maxChromaTxSizes;
    private RowCommands output;
    private int tileColumn;
    private int miRows;
    private int miCols;
    private int miColStart;
    private int miColEnd;
    /** The next superblock row, and the next tile row that starts. */
    private int nextRow;
    private int nextTileRow;

    /**
     * Starts with the first tile of a tile column. The frame has to be {@link DecodingFrame#prepare prepared} already. After it, {@link #parseRow} has to get called for every superblock row of the
     * frame, and then {@link #endTileColumn()}.
     */
    public void startTileColumn(@NotNull DecodingFrame frame, int tileColumn) {
        FrameHeader header = frame.header;
        this.frame = frame;
        this.header = header;
        this.tileColumn = tileColumn;
        this.miRows = header.miRows;
        this.miCols = header.miCols;
        this.miColStart = frame.tiles.columnStarts[tileColumn] * 8;
        this.miColEnd = Math.min(frame.tiles.columnStarts[tileColumn + 1] * 8, header.miCols);
        this.nextRow = 0;
        this.nextTileRow = 0;
        this.probabilities = frame.probabilities.values;
        this.partitionProbabilities = header.frameIsIntra ? IntraFrameProbabilities.PARTITION : this.probabilities;
        this.partitionOffset = header.frameIsIntra ? 0 : Probabilities.PARTITION;
        this.maxChromaTxSizes = Vp9Tables.getMaxChromaTxSizes(header.format);
        this.symbolCounts.clear();
        this.contexts.startTileColumn(header.miCols, header.frameIsIntra);
        if (header.segmentationEnabled) this.segmentIds.startTile(frame);
        this.intraModes.startTile(frame);
        this.residual.startTile(frame);
        if (!header.frameIsIntra) {
            this.referenceRows.startTile(frame);
            this.interModes.startTile(frame, this.miColStart, this.miColEnd);
        }
    }

    /**
     * Adds the counts of the tile column to the ones of the frame. Has to get called after the last row, otherwise the frame adapts its probabilities in the wrong way, and later frames turn into
     * garbage.
     */
    public void endTileColumn() {
        if (!this.header.hasFinalProbabilities()) this.frame.counts.add(this.symbolCounts);
    }

    /**
     * Forgets the frame, so a thread without work doesn't keep its memory alive.
     */
    public void clearFrame() {
        this.frame = null;
        this.output = null;
        this.interModes.clearFrame();
        this.segmentIds.clearFrame();
    }

    /**
     * Parses the next superblock row of the tile column, and goes on with the tile below it when the last one is over.
     *
     * @param output Gets overwritten.
     * @throws IllegalStateException If the data is broken or ends too early. Broken data can also cause other exceptions, like reading outside of an array.
     */
    public void parseRow(@NotNull RowCommands output) {
        TileData tiles = this.frame.tiles;
        // Skips empty tiles too
        while ((this.nextTileRow < tiles.rows) && (tiles.rowStarts[this.nextTileRow] == this.nextRow)) this.startTile(tiles, this.nextTileRow++);
        this.output = output;
        output.start((this.miColEnd - this.miColStart + 7) >> 3);
        this.contexts.startSuperblockRow();
        int miRow = this.nextRow * 8;
        int superblock = 0;
        for (int miCol = this.miColStart; miCol < this.miColEnd; miCol += 8) {
            output.superblockStarts[superblock] = output.size;
            this.referenceRows.startSuperblock(output, superblock);
            this.parsePartition(miRow, miCol, 4);
            superblock++;
        }
        output.superblockStarts[superblock] = output.size;
        this.nextRow++;
        // It could wait until the end of the tile, but the next frames can use the pixels of this row before
        if (this.decoder.isOverrun()) throw new IllegalStateException("VP9 tile ends too early");
    }

    private void startTile(TileData tiles, int tileRow) {
        this.decoder.start(tiles.data, tiles.getOffset(tileRow, this.tileColumn), tiles.getSize(tileRow, this.tileColumn));
        if (this.decoder.flag()) throw new IllegalStateException("VP9 tile has no valid marker");
    }

    /**
     * Parses a square of the picture, which is one block or gets split into smaller ones (decode_partition).
     *
     * @param sizeLog2 Base 2 logarithm of the size of the square in units of 4 luma pixels, 4 for 64x64 to 1 for 8x8.
     */
    private void parsePartition(int miRow, int miCol, int sizeLog2) {
        if ((miRow >= this.miRows) || (miCol >= this.miCols)) return;
        // The next smaller size in units of 8 luma pixels, 0 for 8x8
        int half = (1 << sizeLog2) >> 2;
        boolean hasRows = (miRow + half) < this.miRows;
        boolean hasCols = (miCol + half) < this.miCols;
        int context = this.contexts.partitionContext(miRow, miCol, sizeLog2);
        int probability = this.partitionOffset + (context * 3);
        int partition = Vp9Constants.PARTITION_SPLIT;
        if (hasRows && hasCols) {
            partition = this.decoder.tree(SymbolTrees.PARTITION, this.partitionProbabilities, probability);
        } else if (hasCols) {
            if (!this.decoder.flag(this.partitionProbabilities[probability + 1] & 0xFF)) partition = Vp9Constants.PARTITION_HORZ;
        } else if (hasRows) {
            if (!this.decoder.flag(this.partitionProbabilities[probability + 2] & 0xFF)) partition = Vp9Constants.PARTITION_VERT;
        }
        this.counts[SymbolCounts.PARTITION + (context * 4) + partition]++;
        // subsize_lookup: the sizes of a group are square, HORZ is the largest size with the same width before it, VERT comes before that
        int size = (sizeLog2 - 1) * 3 + Vp9Constants.BLOCK_8X8;
        switch (partition) {
            case Vp9Constants.PARTITION_NONE -> this.parseBlock(miRow, miCol, size);
            case Vp9Constants.PARTITION_HORZ -> {
                this.parseBlock(miRow, miCol, size - 1);
                if (hasRows && (half > 0)) this.parseBlock(miRow + half, miCol, size - 1);
            }
            case Vp9Constants.PARTITION_VERT -> {
                this.parseBlock(miRow, miCol, size - 2);
                if (hasCols && (half > 0)) this.parseBlock(miRow, miCol + half, size - 2);
            }
            default -> {
                if (half == 0) {
                    this.parseBlock(miRow, miCol, Vp9Constants.BLOCK_4X4);
                } else {
                    this.parsePartition(miRow, miCol, sizeLog2 - 1);
                    this.parsePartition(miRow, miCol + half, sizeLog2 - 1);
                    this.parsePartition(miRow + half, miCol, sizeLog2 - 1);
                    this.parsePartition(miRow + half, miCol + half, sizeLog2 - 1);
                }
            }
        }
    }

    /** Reads a block and writes it into the command stream (decode_block). */
    private void parseBlock(int miRow, int miCol, int size) {
        Block block = this.block;
        block.miRow = miRow;
        block.miCol = miCol;
        block.size = size;
        block.width8 = Vp9Tables.BLOCK_WIDTH_8[size];
        block.height8 = Vp9Tables.BLOCK_HEIGHT_8[size];
        block.visibleWidth8 = Math.min(block.width8, this.miCols - miCol);
        block.visibleHeight8 = Math.min(block.height8, this.miRows - miRow);
        this.contexts.startBlock(miRow, miCol);
        if (this.header.frameIsIntra) {
            this.readIntraFrameModeInfo();
        } else {
            this.readInterFrameModeInfo();
        }
        int headerPosition = this.output.size;
        this.writeBlock();
        if (block.skip) {
            this.residual.skip(block);
        } else if (!this.residual.parse(block, this.output) && block.isInter && !block.isSmall()) {
            // An inter block without any coefficient counts as one with skip from here on, also for the contexts of the blocks after it. Only parts of a block smaller than 8x8 still have edges
            block.skip = true;
            this.output.data[headerPosition] |= BlockCommands.HEADER_SKIP;
            this.output.size--;
        }
        this.contexts.finishBlock(block, this.header.segmentationEnabled ? this.segmentIds.segIdPredicted : 0);
    }

    /** Reads everything about a block in an intra frame except for its coefficients (intra_frame_mode_info). */
    private void readIntraFrameModeInfo() {
        Block block = this.block;
        block.segmentId = this.header.segmentationEnabled ? this.segmentIds.readIntra() : 0;
        block.skip = this.readSkip();
        block.isInter = false;
        this.readTxSize(true);
        this.intraModes.readIntraFrame();
    }

    /** Reads everything about a block in a frame that isn't intra, except for its coefficients (inter_frame_mode_info). */
    private void readInterFrameModeInfo() {
        Block block = this.block;
        block.segmentId = this.header.segmentationEnabled ? this.segmentIds.readInter() : 0;
        block.skip = this.readSkip();
        block.isInter = this.readIsInter();
        this.readTxSize(!block.skip || !block.isInter);
        if (block.isInter) {
            this.interModes.read();
        } else {
            this.intraModes.readInterFrame();
        }
        this.frame.motionVectors.store(block, this.miCols);
    }

    /** Reads if the block has no coefficients (read_skip). */
    private boolean readSkip() {
        if (this.header.isFeatureActive(this.block.segmentId, Vp9Constants.SEG_LVL_SKIP)) return true;
        int context = this.contexts.skipContext();
        int skip = this.decoder.bit(this.probabilities[Probabilities.SKIP + context] & 0xFF);
        this.counts[SymbolCounts.SKIP + (context * 2) + skip]++;
        return skip != 0;
    }

    /** Reads if it's an inter block (read_is_inter). */
    private boolean readIsInter() {
        int segmentId = this.block.segmentId;
        if (this.header.isFeatureActive(segmentId, Vp9Constants.SEG_LVL_REF_FRAME)) return this.header.getFeatureData(segmentId, Vp9Constants.SEG_LVL_REF_FRAME) != Vp9Constants.INTRA_FRAME;
        int context = ReferenceContexts.IS_INTER[this.contexts.referenceIndex()];
        int isInter = this.decoder.bit(this.probabilities[Probabilities.IS_INTER + context] & 0xFF);
        this.counts[SymbolCounts.IS_INTER + (context * 2) + isInter]++;
        return isInter != 0;
    }

    /**
     * Reads the transform size of the block, and calculates the one for chroma from it (read_tx_size and get_uv_tx_size).
     *
     * @param allowSelect False if the block always uses the largest size that the frame allows, even if other blocks have their own ones.
     */
    private void readTxSize(boolean allowSelect) {
        Block block = this.block;
        int txMode = this.frame.compressedHeader.txMode;
        int maxTxSize = Vp9Tables.MAX_TX_SIZE[block.size];
        if (allowSelect && (txMode == Vp9Constants.TX_MODE_SELECT) && (maxTxSize > 0)) {
            int context = this.contexts.txSizeContext(maxTxSize);
            int probability = TX_PROBABILITIES[maxTxSize] + (context * maxTxSize);
            int txSize = 0;
            while ((txSize < maxTxSize) && this.decoder.flag(this.probabilities[probability + txSize] & 0xFF)) txSize++;
            this.counts[TX_COUNTS[maxTxSize] + (context * (maxTxSize + 1)) + txSize]++;
            block.txSize = txSize;
        } else {
            block.txSize = Math.min(maxTxSize, txMode);
        }
        int maxChromaTxSize = this.maxChromaTxSizes[block.size];
        if (maxChromaTxSize < 0) throw new IllegalStateException("VP9 block has a size that its chroma format doesn't allow");
        block.chromaTxSize = Math.min(block.txSize, maxChromaTxSize);
    }

    /**
     * Writes everything of a block except for its transform blocks into the command stream, and adds up which rows of the reference frames it needs.
     */
    private void writeBlock() {
        Block block = this.block;
        int[] data = this.output.ensure(MAX_BLOCK_INTS);
        int position = this.output.size;
        int header = block.size | (block.txSize << BlockCommands.HEADER_TX_SIZE_SHIFT) | (block.chromaTxSize << BlockCommands.HEADER_CHROMA_TX_SIZE_SHIFT);
        if (block.skip) header |= BlockCommands.HEADER_SKIP;
        int mode = (block.isInter && (block.interMode != Vp9Constants.ZEROMV)) ? 1 : 0;
        int refFrame = block.isInter ? block.refFrame0 : Vp9Constants.INTRA_FRAME;
        header |= this.header.loopFilterLevels[(block.segmentId * 8) + (refFrame * 2) + mode] << BlockCommands.HEADER_FILTER_LEVEL_SHIFT;
        data[position + 1] = (block.miRow << 16) | block.miCol;
        if (block.isInter) {
            data[position] = header | BlockCommands.HEADER_INTER | (block.refFrame0 << BlockCommands.HEADER_REF0_SHIFT) | (block.refFrame1 << BlockCommands.HEADER_REF1_SHIFT) | (block.interpFilter << BlockCommands.HEADER_FILTER_SHIFT);
            this.output.size = this.writeMvs(data, position + 2);
        } else {
            data[position] = header;
            data[position + 2] = block.intraModes | (block.uvMode << BlockCommands.INTRA_CHROMA_MODE_SHIFT);
            this.output.size = position + 3;
        }
    }

    private int writeMvs(int[] data, int position) {
        Block block = this.block;
        int endRow = (block.miRow + block.height8) * 8;
        boolean small = block.isSmall();
        // Larger blocks have their motion vectors in the last part
        for (int part = small ? 0 : 3; part < 4; part++) {
            int mv = block.mvs[part * 2];
            data[position++] = mv;
            this.referenceRows.add(block.refFrame0, endRow, mv, small);
            if (block.isCompound()) {
                mv = block.mvs[(part * 2) + 1];
                data[position++] = mv;
                this.referenceRows.add(block.refFrame1, endRow, mv, small);
            }
        }
        return position;
    }

}
