package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * The samples of a track that are described by the Sample Table Box (stbl, ISO/IEC 14496-12, section 8.5). {@link #load(int)} goes to any of them, and the getters without a parameter then tell about
 * it. Going through them in ascending order is the fastest.<br>
 * <b>Get everything that's needed right after {@link #load(int)}</b>, and never expect that the current sample is still the same later. The {@link SampleReader} and the {@link SampleSearch} of a
 * track share one table, and a search loads many other samples. Apart from that, everything that this remembers only makes the next call faster. So after a failed read, the same call can just get
 * repeated.
 */
final class SampleTable {

    private static final int CHECKPOINT_DISTANCE = 256;
    /** How far the order of the times can differ from the order of the samples. The supported codecs never change the order, so this only is a limit for broken files. */
    private static final int MAX_REORDERED_SAMPLES = 32;

    private final SampleSizes sizes;
    private final DecodingTimes times;
    private final TimeOffsets offsets;
    private final SampleChunks chunks;
    private final Table chunkPositions;
    private final boolean largePositions;
    /** The numbers of the key frames, starting with 1 (stss). NULL if every sample is one. */
    @Nullable
    private final Table keyFrames;

    // The chunk of the last sample
    private int chunkStart;
    private int chunkEnd;
    private long chunkPosition;
    private int chunkDescription;
    /** The sizes of all samples in the chunk that come before this one are added up already. */
    private int summedSample;
    private long sum;
    /** Some files store all samples of a track in a single chunk. */
    private final Checkpoints sums = new Checkpoints(CHECKPOINT_DISTANCE);

    // The key frames around the last sample
    private int keyFrameIndex = -1;
    private int keyFrame;
    private int nextKeyFrame;

    // The current sample
    private int sample;
    private long position;
    private long size;

    SampleTable(@NotNull SampleSizes sizes, @NotNull DecodingTimes times, @NotNull TimeOffsets offsets, @NotNull SampleChunks chunks, @NotNull Table chunkPositions, boolean largePositions, @Nullable Table keyFrames) {
        this.sizes = sizes;
        this.times = times;
        this.offsets = offsets;
        this.chunks = chunks;
        this.chunkPositions = chunkPositions;
        this.largePositions = largePositions;
        this.keyFrames = keyFrames;
    }

    int getCount() {
        return this.sizes.getCount();
    }

    /**
     * Goes to a sample.
     *
     * @param sample Number of the sample, starting with 0.
     * @return FALSE if there is no such sample, which is also the case if the tables contradict each other.
     */
    boolean load(int sample) throws IOException {
        if (sample < 0 || sample >= this.sizes.getCount()) return false;
        if ((sample < this.chunkStart || sample >= this.chunkEnd) && !this.enterChunk(sample)) return false;
        long size = this.sizes.get(sample);
        long position = this.chunkPosition + (this.sizes.isConstant() ? (sample - this.chunkStart) * size : this.sumSizes(sample));
        this.sample = sample;
        this.size = size;
        // Sums that are too large only exist in broken files. Nothing is stored there.
        this.position = (this.chunkPosition < 0 || position < 0) ? Long.MAX_VALUE : position;
        return true;
    }

    private boolean enterChunk(int sample) throws IOException {
        this.chunks.moveToSample(sample);
        long samplesPerChunk = this.chunks.getSamplesPerChunk();
        if (samplesPerChunk == 0) return false;
        long index = (sample - this.chunks.getFirstSample()) / samplesPerChunk;
        long chunk = this.chunks.getFirstChunk() + index;
        if (chunk < 0 || chunk >= this.chunkPositions.size()) return false;
        this.chunkPosition = this.getChunkPosition((int) chunk);
        this.chunkDescription = this.chunks.getDescription();
        long start = this.chunks.getFirstSample() + index * samplesPerChunk;
        this.chunkStart = (int) start;
        this.chunkEnd = (int) Math.min(this.sizes.getCount(), start + samplesPerChunk);
        this.summedSample = this.chunkStart;
        this.sum = 0;
        this.sums.clear();
        this.sums.add(0, this.chunkStart, 0);
        return true;
    }

    private long getChunkPosition(int chunk) throws IOException {
        return this.largePositions ? this.chunkPositions.getLong(chunk, 0) : (this.chunkPositions.getInt(chunk, 0) & 0xFFFFFFFFL);
    }

    /**
     * If the last samples aren't in the file, because it's cut off. Only looks at the last chunk.
     *
     * @param end End of the file.
     */
    boolean isCutOff(long end) throws IOException {
        int chunk = this.chunkPositions.size() - 1;
        if (chunk < 0) return false;
        long left = end - this.getChunkPosition(chunk);
        int first = (int) Math.max(0, this.getCount() - this.chunks.getLastSamplesPerChunk());
        if (this.sizes.isConstant()) return left < (this.getCount() - first) * this.sizes.get(first);
        for (int i = first; i < this.getCount() && left >= 0; i++) left -= this.sizes.get(i);
        return left < 0;
    }

    /**
     * Returns how far the sample is away from the start of its chunk.
     */
    private long sumSizes(int sample) throws IOException {
        if (sample < this.summedSample || sample - this.summedSample > CHECKPOINT_DISTANCE) {
            int checkpoint = this.sums.findByStart(sample);
            if (sample < this.summedSample || this.sums.getStart(checkpoint) > this.summedSample) {
                this.sum = this.sums.getValue(checkpoint);
                this.summedSample = (int) this.sums.getStart(checkpoint);
            }
        }
        while (this.summedSample < sample) {
            this.sum += this.sizes.get(this.summedSample);
            this.summedSample++;
            this.sums.add(this.summedSample - this.chunkStart, this.summedSample, this.sum);
        }
        return this.sum;
    }

    /**
     * If all samples have the same size.
     */
    boolean isSizeConstant() {
        return this.sizes.isConstant();
    }

    /**
     * Counts how many samples with the same size and duration are stored directly behind each other, starting with the current one.
     *
     * @param max Doesn't count more than that. At least 1.
     */
    int countEqualSamples(int max) throws IOException {
        this.times.moveToSample(this.sample);
        int end = (int) Math.min(Math.min(this.chunkEnd, this.times.getEndSample()), (long) this.sample + max);
        if (this.sizes.isConstant()) return end - this.sample;
        int next = this.sample + 1;
        while (next < end && this.sizes.get(next) == this.size) next++;
        return next - this.sample;
    }

    /**
     * Position of the data in the file.
     */
    long getPosition() {
        return this.position;
    }

    long getSize() {
        return this.size;
    }

    /**
     * Number of the sample entry, starting with 1.
     */
    int getDescription() {
        return this.chunkDescription;
    }

    /**
     * The first sample behind the chunk of the current one.
     */
    int getChunkEnd() {
        return this.chunkEnd;
    }

    /**
     * When the current sample gets shown, in ticks of the track.
     */
    long getTime() throws IOException {
        return this.getTime(this.sample);
    }

    /**
     * Like {@link #getTime()} for any sample.
     */
    long getTime(int sample) throws IOException {
        this.times.moveToSample(sample);
        this.offsets.moveToSample(sample);
        return this.times.getTime(sample) + this.offsets.getOffset();
    }

    /**
     * Duration of the current sample in ticks of the track.
     */
    long getDuration() throws IOException {
        this.times.moveToSample(this.sample);
        return this.times.getDuration();
    }

    boolean isKeyFrame() throws IOException {
        return this.findKeyFrame(this.sample) == this.sample;
    }

    /**
     * Returns the last key frame that isn't behind the sample, or -1 if there is none.
     */
    int findKeyFrame(int sample) throws IOException {
        if (this.keyFrames == null) return sample;
        if (sample < this.keyFrame || sample >= this.nextKeyFrame) {
            int index = this.keyFrameIndex + 1;
            // Mostly it's just the next one
            if (sample < this.getKeyFrame(index) || sample >= this.getKeyFrame(index + 1)) index = this.keyFrames.findLast(sample + 1L, false);
            int keyFrame = this.getKeyFrame(index);
            this.nextKeyFrame = this.getKeyFrame(index + 1);
            this.keyFrame = keyFrame;
            this.keyFrameIndex = index;
        }
        return this.keyFrame;
    }

    /**
     * Returns the first key frame of the track. If there is none at all, that's just the first sample.
     */
    int getFirstKeyFrame() throws IOException {
        int keyFrame = (this.keyFrames == null) ? 0 : this.getKeyFrame(0);
        return (keyFrame < 0 || keyFrame >= this.getCount()) ? 0 : keyFrame;
    }

    private int getKeyFrame(int index) throws IOException {
        if (index < 0) return -1;
        if (index >= this.keyFrames.size()) return Integer.MAX_VALUE;
        // Sample numbers above 31 bits only exist in broken files
        return (int) Math.min(Integer.MAX_VALUE, (this.keyFrames.getInt(index, 0) & 0xFFFFFFFFL) - 1);
    }

    /**
     * Returns the last sample that gets shown at the time or before it, or -1 if there is none.
     *
     * @param shownTime In ticks of the track.
     */
    int findSample(long shownTime) throws IOException {
        // The offsets below can't cause an overflow then
        long time = Math.max(-RunTable.MAX_SUM, Math.min(RunTable.MAX_SUM, shownTime));
        int last = this.getCount() - 1;
        if (last < 0) return -1;
        int sample = (int) Math.min(last, this.times.find(time));
        if (this.offsets.isEmpty()) return sample;
        // The times in the table are the ones for decoding. The difference to the real ones is normally the same for all samples.
        this.offsets.moveToSample(Math.max(0, sample));
        if (this.offsets.getOffset() != 0) sample = (int) Math.min(last, this.times.find(time - this.offsets.getOffset()));
        for (int i = 0; i < MAX_REORDERED_SAMPLES && sample < last && this.getTime(sample + 1) <= time; i++) sample++;
        for (int i = 0; i < MAX_REORDERED_SAMPLES && sample >= 0 && this.getTime(sample) > time; i++) sample--;
        return sample;
    }

    /**
     * Returns how long the first samples take together, in ticks of the track. That's also when the one behind them gets decoded.
     */
    long getDecodingTime(int count) throws IOException {
        if (count == 0) return 0;
        this.times.moveToSample(count - 1);
        return this.times.getTime(count - 1) + this.times.getDuration();
    }

    /**
     * Returns when the last sample ends, in ticks of the track.
     */
    long findEnd() throws IOException {
        int last = this.getCount() - 1;
        return (last < 0) ? 0 : this.getTime(last) + this.times.getDuration();
    }

}
