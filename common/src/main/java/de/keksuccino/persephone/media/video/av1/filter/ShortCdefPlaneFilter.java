package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

/**
 * Filters the blocks of a stripe of video with 10 or 12 bits. With 10 bits, a {@link ShortCdefBatch} and a {@link ShortCdefCrossFilter} filter nearly all blocks. The others wait in a second queue for a
 * {@link WideCdefBatch}, which also filters everything with 12 bits.
 */
final class ShortCdefPlaneFilter extends CdefPlaneFilter {

    private final ShortCdefCrossFilter crossFilter;
    private final CdefQueue wideQueue;

    /**
     * The other parameters are the ones of {@link CdefSource}.
     *
     * @param bitDepth 10 or 12.
     */
    ShortCdefPlaneFilter(int plane, boolean both, int blockRows, int bitDepth) {
        this(new ShortCdefSource(plane, both, blockRows), new ShortCdefCrossFilter(both), new CdefQueue(new WideCdefBatch(bitDepth), bitDepth), bitDepth);
    }

    private ShortCdefPlaneFilter(@NotNull ShortCdefSource source, @NotNull ShortCdefCrossFilter crossFilter, @NotNull CdefQueue wideQueue, int bitDepth) {
        super(source, (bitDepth == 10) ? new ShortCdefBatch(wideQueue) : new WideCdefBatch(bitDepth), crossFilter, bitDepth);
        this.crossFilter = crossFilter;
        this.wideQueue = wideQueue;
    }

    @Override
    void start(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean @NotNull [] needed, int damping) {
        super.start(frame, stripe, startBlockRow, endBlockRow, needed, damping);
        this.wideQueue.clear();
    }

    @Override
    void filter(int column, int direction, int primaryStrength, int secondaryStrength) {
        int position = this.position + (column * this.source.blockBytes);
        int picturePosition = this.picturePosition + (column * this.source.pictureBlockBytes);
        this.queue.add(position, picturePosition, direction | (this.getEdges(column) << CdefQueue.EDGES_SHIFT), primaryStrength, secondaryStrength);
    }

    @Override
    protected void filterRun(int[] columns, int start, int end, int strength) {
        super.filterRun(columns, start, end, strength);
        for (int i = start; i < end; i++) {
            if (this.crossFilter.hasLargeDifference(columns[i])) this.filter(columns[i], 0, 0, strength);
        }
    }

    @Override
    void finish() {
        super.finish();
        this.wideQueue.filter(this.source, this.frame.picture, this.damping);
    }

}
