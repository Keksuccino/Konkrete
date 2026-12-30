package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * A table that describes the samples of a track in runs: every entry stands for several samples in a row, and only the entries before it tell which samples these are. This remembers the run that got used
 * last, so going through the samples in their order is fast, and {@link Checkpoints} make jumps fast.<br>
 * The last run never ends, because the number of samples comes from another table. An empty table is a single run whose fields are 0.
 */
abstract class RunTable {

    /** Every sum stays below this limit, so adding something small to it can't cause an overflow. */
    static final long MAX_SUM = 1L << 61;
    /** Limit for a single run, so a whole block of the table never causes an overflow. */
    private static final long MAX_RUN = 1L << 50;

    /** How many runs get looked at one by one before it makes sense to look at groups of them. */
    private static final int MAX_SINGLE_RUNS = 8;
    private static final int SMALL_GROUP = 64;

    private final Table table;
    private final boolean chunks;
    private final Checkpoints checkpoints;

    // The current run
    private int entry = -1;
    private long firstSample;
    private long endSample;
    private long startTime;
    private long endTime;
    /** The numbers that the entry consists of. */
    private final int[] fields = new int[3];

    /**
     * @param chunks If the entries are the ones of {@link SampleChunks}. All others start with the number of samples and a value for all of them.
     */
    protected RunTable(@NotNull Table table, boolean chunks) {
        this.table = table;
        this.chunks = chunks;
        // One at the start of every block, so a jump never has to read more than one of them, except in very long videos
        this.checkpoints = new Checkpoints(table.getBlockSize());
        this.checkpoints.add(0, 0, 0);
        if (table.size() == 0) {
            this.entry = 0;
            this.endSample = Long.MAX_VALUE;
            this.endTime = Long.MAX_VALUE;
        }
    }

    final boolean isEmpty() {
        return this.table.size() == 0;
    }

    /**
     * Goes to the run with the sample.
     */
    final void moveToSample(long sample) throws IOException {
        if (sample < this.firstSample || sample >= this.endSample) this.search(sample, false, this.checkpoints.findByStart(sample), sample < this.firstSample);
    }

    /**
     * Goes to the last run that starts at the time or before it, or to the first run if there is none. Only for {@link DecodingTimes}.
     *
     * @param time Less than {@link Long#MAX_VALUE}, which is the end of the last run.
     */
    protected final void moveToTime(long time) throws IOException {
        if (time < this.startTime || time >= this.endTime) this.search(time, true, this.checkpoints.findByValue(time), time < this.startTime);
    }

    /**
     * Starts at the checkpoint, or at the current run if that's closer.
     */
    private void search(long target, boolean byTime, int checkpoint, boolean back) throws IOException {
        // The single run of an empty table is always the current one, and there is no entry to read
        if (this.isEmpty()) return;
        int known = Math.max(0, checkpoint);
        if (this.entry < 0 || back || this.checkpoints.getEntry(known) > this.entry) {
            this.scan(target, byTime, this.checkpoints.getEntry(known), this.checkpoints.getStart(known), this.checkpoints.getValue(known));
        } else {
            this.scan(target, byTime, this.entry, this.firstSample, this.startTime);
        }
    }

    /**
     * Goes from run to run until the end of one is behind the target. The first jump in a long video goes through hundreds of thousands of them. So if the target isn't one of the next runs, the ones in
     * front of it get left out in groups, first in large ones, then in smaller ones.<br>
     * If a read fails, the run from before stays the current one.
     */
    private void scan(long target, boolean byTime, int entry, long firstSample, long startTime) throws IOException {
        int last = this.table.size() - 1;
        int group = 1;
        int single = entry + MAX_SINGLE_RUNS;
        while (entry < last) {
            if (entry == single) group = this.table.getBlockSize();
            int end = entry + 1;
            long endSample;
            long endTime;
            if (group == 1) {
                endSample = firstSample + this.readLength(entry);
                endTime = this.chunks ? 0 : startTime + getDuration(this.table.getLong(entry, 0));
            } else {
                byte[] block = this.table.getBlock(entry);
                end = Math.min(Math.min(this.table.getBlockEnd(), last), entry + group);
                int from = (entry - this.table.getBlockStart()) * this.table.getEntrySize();
                int to = (end - this.table.getBlockStart()) * this.table.getEntrySize();
                // The last run of chunks can need the next block, which replaces this one
                endSample = firstSample + (this.chunks ? sumChunkRuns(block, from, to - SampleChunks.ENTRY_SIZE) + this.readLength(end - 1) : sumSamples(block, from, to));
                endTime = this.chunks ? 0 : startTime + sumTimes(block, from, to);
            }
            if (target < (byTime ? endTime : endSample)) {
                if (group == 1) {
                    this.setRun(entry, firstSample, endSample, startTime, endTime);
                    return;
                }
                // It's somewhere in this group
                group = (group > SMALL_GROUP) ? SMALL_GROUP : 1;
                single = -1;
                continue;
            }
            entry = end;
            firstSample = Math.min(MAX_SUM, endSample);
            startTime = Math.min(MAX_SUM, endTime);
            this.checkpoints.add(entry, firstSample, startTime);
        }
        this.setRun(last, firstSample, Long.MAX_VALUE, startTime, Long.MAX_VALUE);
    }

    private void setRun(int entry, long firstSample, long endSample, long startTime, long endTime) throws IOException {
        int field1 = this.table.getInt(entry, 0);
        int field2 = this.table.getInt(entry, 4);
        int field3 = this.chunks ? this.table.getInt(entry, 8) : 0;
        // Only here, everything got read
        this.entry = entry;
        this.firstSample = firstSample;
        this.endSample = endSample;
        this.startTime = startTime;
        this.endTime = endTime;
        this.fields[0] = field1;
        this.fields[1] = field2;
        this.fields[2] = field3;
    }

    /**
     * Reads how many samples a run has. Not for the last one.
     */
    private long readLength(int entry) throws IOException {
        int start = this.table.getInt(entry, 0);
        return this.chunks ? getLength(start, this.table.getInt(entry, 4), this.table.getInt(entry + 1, 0)) : (start & 0xFFFFFFFFL);
    }

    private static long sumSamples(byte[] block, int from, int to) {
        long sum = 0;
        for (int i = from; i < to; i += DecodingTimes.ENTRY_SIZE) sum += BoxReader.getUnsignedInt(block, i);
        return sum;
    }

    private static long sumTimes(byte[] block, int from, int to) {
        long sum = 0;
        for (int i = from; i < to; i += DecodingTimes.ENTRY_SIZE) sum += getDuration(BoxReader.getLong(block, i));
        return sum;
    }

    private static long sumChunkRuns(byte[] block, int from, int to) {
        long sum = 0;
        for (int i = from; i < to; i += SampleChunks.ENTRY_SIZE) sum += getLength(BoxReader.getInt(block, i), BoxReader.getInt(block, i + 4), BoxReader.getInt(block, i + SampleChunks.ENTRY_SIZE));
        return sum;
    }

    /**
     * Duration of a complete run. The number of its samples is in the upper half of the entry.
     */
    private static long getDuration(long run) {
        return Math.min(MAX_RUN, (run >>> 32) * DecodingTimes.toDuration((int) run));
    }

    /**
     * Number of samples in a run of chunks, which goes on up to the chunk where the next one starts. The factors are only smaller than the real values for broken files.
     */
    private static long getLength(int firstChunk, int samplesPerChunk, int nextChunk) {
        long chunks = Math.max(0, Math.min(Integer.MAX_VALUE, (nextChunk & 0xFFFFFFFFL) - (firstChunk & 0xFFFFFFFFL)));
        return Math.min(MAX_RUN, chunks * Math.min(Integer.MAX_VALUE, samplesPerChunk & 0xFFFFFFFFL));
    }

    /**
     * The first sample of the current run.
     */
    final long getFirstSample() {
        return this.firstSample;
    }

    /**
     * The first sample behind the current run.
     */
    final long getEndSample() {
        return this.endSample;
    }

    /**
     * When the current run starts. Only for {@link DecodingTimes}.
     */
    protected final long getStartTime() {
        return this.startTime;
    }

    /**
     * One of the numbers that the entry of the current run consists of.
     */
    protected final int getField(int index) {
        return this.fields[index];
    }

    /**
     * Like {@link #getField(int)}, but for the last run, no matter which one is the current one.
     */
    protected final int getLastField(int index) throws IOException {
        return this.isEmpty() ? 0 : this.table.getInt(this.table.size() - 1, index * 4);
    }

}
