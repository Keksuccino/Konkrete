package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.entropy.SymbolTrees;
import de.keksuccino.persephone.media.video.vp9.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads the segment ids of blocks (sections 6.4.7, 6.4.9 and 6.4.12 of the specification). Only for frames with segmentation.
 */
final class SegmentIdParser {

    private final BoolDecoder decoder;
    private final Block block;
    private final BlockContexts contexts;

    private FrameHeader header;
    private int miCols;
    @Nullable
    private byte[] ids;
    /** PrevSegmentIds. NULL if all of them are 0. */
    @Nullable
    private byte[] previousIds;
    /** seg_id_predicted of the last block, 0 if the frame doesn't have it. */
    int segIdPredicted;

    SegmentIdParser(@NotNull BoolDecoder decoder, @NotNull Block block, @NotNull BlockContexts contexts) {
        this.decoder = decoder;
        this.block = block;
        this.contexts = contexts;
    }

    void startTile(@NotNull DecodingFrame frame) {
        this.header = frame.header;
        this.miCols = frame.header.miCols;
        this.ids = (frame.segmentIds != null) ? frame.segmentIds.ids : null;
        this.previousIds = (frame.previousSegmentIds != null) ? frame.previousSegmentIds.ids : null;
        this.segIdPredicted = 0;
    }

    void clearFrame() {
        this.ids = null;
        this.previousIds = null;
    }

    /** intra_segment_id. */
    int readIntra() {
        // Intra frames always start with an empty map, so there is nothing to take over without an update
        return this.header.segmentationUpdateMap ? this.store(this.readSegmentId()) : 0;
    }

    /** inter_segment_id. */
    int readInter() {
        if (!this.header.segmentationUpdateMap) return this.predict();
        if (!this.header.segmentationTemporalUpdate) return this.store(this.readSegmentId());
        this.segIdPredicted = this.decoder.bit(this.header.segmentationPredProbs[this.contexts.segIdPredictedContext()] & 0xFF);
        return this.store((this.segIdPredicted != 0) ? this.predict() : this.readSegmentId());
    }

    /** segment_id. */
    private int readSegmentId() {
        return this.decoder.tree(SymbolTrees.SEGMENT_ID, this.header.segmentationTreeProbs, 0);
    }

    /**
     * get_segment_id: the smallest id that the last map has in the area of the block.
     */
    private int predict() {
        byte[] previous = this.previousIds;
        if (previous == null) return 0;
        Block block = this.block;
        int id = 7;
        for (int row = block.miRow; row < (block.miRow + block.visibleHeight8); row++) {
            for (int index = (row * this.miCols) + block.miCol, end = index + block.visibleWidth8; index < end; index++) {
                id = Math.min(id, previous[index]);
            }
        }
        return id;
    }

    private int store(int id) {
        Block block = this.block;
        for (int row = block.miRow; row < (block.miRow + block.visibleHeight8); row++) {
            int index = (row * this.miCols) + block.miCol;
            Arrays.fill(this.ids, index, index + block.visibleWidth8, (byte) id);
        }
        return id;
    }

}
