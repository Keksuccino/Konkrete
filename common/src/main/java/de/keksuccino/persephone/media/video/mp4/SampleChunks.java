package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The Sample to Chunk Box (stsc, ISO/IEC 14496-12, section 8.7.4): in which chunk a sample is. Every entry stands for a run of chunks with the same number of samples.
 */
final class SampleChunks extends RunTable {

    static final int ENTRY_SIZE = 12;

    SampleChunks(@NotNull Table table) {
        super(table, true);
    }

    /**
     * Number of the first chunk of the current run, starting with 0. Can be -1 if the table is broken.
     */
    long getFirstChunk() {
        return (this.getField(0) & 0xFFFFFFFFL) - 1;
    }

    /**
     * How many samples every chunk of the current run has.
     */
    long getSamplesPerChunk() {
        return this.getField(1) & 0xFFFFFFFFL;
    }

    /**
     * Like {@link #getSamplesPerChunk()}, but for the last run, without going there.
     */
    long getLastSamplesPerChunk() throws IOException {
        return this.getLastField(1) & 0xFFFFFFFFL;
    }

    /**
     * Number of the sample entry that belongs to the samples of the current run, starting with 1.
     */
    int getDescription() {
        return this.getField(2);
    }

}
