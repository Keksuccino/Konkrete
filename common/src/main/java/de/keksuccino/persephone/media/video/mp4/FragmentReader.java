package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Goes through the samples that one track has in a movie fragment (moof, ISO/IEC 14496-12, section 8.8.4), one after the other.<br>
 * When a read fails, {@link #next()} can get called again and tries the same sample again.<br>
 * For PCM, a sample is one {@link PcmPiece} everywhere in this class.
 */
final class FragmentReader {

    /** The flag sample_is_non_sync_sample (section 8.8.3.1). */
    private static final int NO_KEY_FRAME_FLAG = 0x10000;
    /** See {@link #checkEnd(long)}. */
    private static final int CHECK_DISTANCE = 4096;

    private final BoxReader reader;
    private final Movie movie;
    private final long track;
    private final TrackFragmentHeader header;
    private final TrackRun run;
    /** The current sample, NULL for all other codecs. */
    @Nullable
    private final PcmPiece pcm;

    // Where to go on. All ends are exclusive.
    private long fragment;
    private long fragmentEnd;
    private long nextTrackFragment;
    private long nextRun;
    private long runsEnd;
    private int nextSample;
    /** Where the next piece starts in this sample. Only for PCM. */
    private long nextPcmOffset;
    private int runSize;
    private long base;
    private long nextPosition;
    private long nextTime;
    private FragmentDefaults defaults = FragmentDefaults.NONE;

    /** Only old files need this, see {@link #findDataEnd(long)}. */
    @Nullable
    private TrackRun measuredRun;
    private long measuredEnd;
    private long measuredDataEnd;

    // The current sample
    private int index;
    private long position;
    private long size;
    private long time;
    private long duration;
    private int flags;
    private int description;

    FragmentReader(@NotNull BoxReader reader, @NotNull Movie movie, long track) {
        this.reader = reader;
        this.movie = movie;
        this.track = track;
        this.header = new TrackFragmentHeader(reader, movie);
        this.run = new TrackRun(reader);
        TrackBox box = movie.findTrack(track);
        int pcmFrameSize = (box != null) ? box.getPcmFrameSize() : 0;
        this.pcm = (pcmFrameSize > 0) ? new PcmPiece(pcmFrameSize) : null;
    }

    /**
     * Goes to the start of a movie fragment. If there is no movie fragment at the position, that's no error, {@link #next()} just returns FALSE right away then.
     *
     * @param fragment Position of the movie fragment in the file.
     * @param time When its first sample gets decoded, in ticks of the track, in case the fragment itself doesn't tell it.
     */
    void open(long fragment, long time) throws IOException {
        boolean valid = this.reader.readBox(fragment, this.reader.getEnd()) && this.reader.getType() == BoxTypes.MOOF;
        this.fragment = fragment;
        this.fragmentEnd = valid ? this.reader.getDataEnd() : fragment;
        this.nextTrackFragment = valid ? this.reader.getDataPosition() : fragment;
        this.nextRun = 0;
        this.runsEnd = 0;
        this.nextSample = 0;
        this.runSize = 0;
        this.nextTime = time;
        this.measuredEnd = this.nextTrackFragment;
        this.measuredDataEnd = fragment;
        this.index = -1;
    }

    /**
     * Goes to the next sample of the track.
     *
     * @return FALSE at the end of the fragment.
     */
    boolean next() throws IOException {
        while (this.nextSample >= this.runSize) {
            if (!this.enterNextRun() && !this.enterNextTrackFragment()) return false;
        }
        int sample = this.nextSample;
        long duration = this.run.getDuration(sample);
        long size = this.run.getSize(sample);
        int flags = this.run.getFlags(sample);
        int timeOffset = this.run.getTimeOffset(sample);
        int count = 1;
        long nextPcmOffset = 0;
        if (this.pcm != null && this.canBeSplit(size)) {
            this.pcm.choose(this.nextPcmOffset, size, duration, this.countEqualSamples(sample, size, duration, this.pcm.getMaxSamples(size)));
            count = this.pcm.samples;
            size = this.pcm.size;
            duration = this.pcm.duration;
            nextPcmOffset = this.pcm.nextOffset;
        }
        if ((sample + count) / CHECK_DISTANCE != sample / CHECK_DISTANCE && this.run.isSizeConstant()) this.checkEnd(this.nextPosition);
        // Only here, everything got read
        this.position = (this.nextPosition < 0) ? Long.MAX_VALUE : this.nextPosition;
        this.size = size;
        this.time = this.nextTime + timeOffset;
        this.duration = duration;
        this.flags = flags;
        this.description = this.defaults.description();
        this.nextSample += count;
        this.nextPcmOffset = nextPcmOffset;
        this.nextPosition += size;
        this.nextTime = Math.min(RunTable.MAX_SUM, this.nextTime + duration);
        this.index++;
        return true;
    }

    /**
     * If a sample of PCM is small enough and completely in the file. All others can't get played, see {@link MediaTrack#isPlayable(long, long, int)}. They stay in one piece, so they can get left out at
     * once. Broken files can have samples with gigabytes, and going through millions of pieces of them would take forever.
     */
    private boolean canBeSplit(long size) throws IOException {
        return size > 0 && size <= MediaTrack.MAX_SAMPLE_SIZE && size - this.nextPcmOffset <= this.reader.getEnd() - this.nextPosition;
    }

    /**
     * Counts how many samples of the run with the same size and duration are behind each other. If the file is cut off, only the ones in front of its end count.
     */
    private int countEqualSamples(int sample, long size, long duration, int max) throws IOException {
        long stored = Math.max(1, (this.reader.getEnd() - this.nextPosition) / size);
        int end = (int) Math.min(this.runSize, sample + Math.min(max, stored));
        if (this.run.isSizeConstant() && this.run.isDurationConstant()) return end - sample;
        int next = sample + 1;
        while (next < end && this.run.getSize(next) == size && this.run.getDuration(next) == duration) next++;
        return next - sample;
    }

    /**
     * Samples of the same size don't need a list, so a broken file can claim to have billions of them. As long as nobody knows where the file ends, this finds out from time to time if they still exist.
     */
    private void checkEnd(long position) throws IOException {
        if (this.reader.getEnd() == Long.MAX_VALUE && position >= 0 && this.reader.read(position, new byte[1], 0, 1) < 1) this.reader.setLimit(position);
    }

    private boolean enterNextRun() throws IOException {
        while (this.reader.readChild(this.nextRun, this.runsEnd)) {
            long next = this.reader.getDataEnd();
            boolean valid = this.reader.getType() == BoxTypes.TRUN && this.run.read(this.defaults);
            this.nextRun = next;
            if (!valid) continue;
            if (this.run.hasDataOffset()) this.nextPosition = this.base + this.run.getDataOffset();
            this.nextSample = 0;
            this.nextPcmOffset = 0;
            this.runSize = this.run.size();
            if (this.run.isSizeConstant() && this.defaults.size() == 0) this.skipConstantRun();
            return true;
        }
        return false;
    }

    private boolean enterNextTrackFragment() throws IOException {
        while (this.reader.readChild(this.nextTrackFragment, this.fragmentEnd)) {
            long start = this.nextTrackFragment;
            long end = this.reader.getDataEnd();
            if (this.reader.getType() != BoxTypes.TRAF || !this.header.read(this.reader.getDataPosition(), end) || this.header.getTrack() != this.track) {
                this.nextTrackFragment = end;
                continue;
            }
            long base = this.header.continuesData() ? this.findDataEnd(start) : this.header.getBase(this.fragment);
            this.base = base;
            this.nextPosition = base;
            this.defaults = this.header.getDefaults();
            if (this.header.getTime() != TrackFragmentHeader.NO_TIME) this.nextTime = this.header.getTime();
            this.nextRun = this.header.getRuns();
            this.runsEnd = end;
            this.nextSample = 0;
            this.runSize = 0;
            this.nextTrackFragment = end;
            return true;
        }
        return false;
    }

    /**
     * Returns where the data of all track fragments in front of the given one ends, no matter which tracks they belong to. If there are none, that's the start of the movie fragment.
     */
    private long findDataEnd(long trackFragment) throws IOException {
        TrackFragmentHeader header = new TrackFragmentHeader(this.reader, this.movie);
        while (this.measuredEnd < trackFragment && this.reader.readChild(this.measuredEnd, this.fragmentEnd)) {
            long end = this.reader.getDataEnd();
            long dataEnd = this.measuredDataEnd;
            if (this.reader.getType() == BoxTypes.TRAF && header.read(this.reader.getDataPosition(), end)) {
                dataEnd = this.measureData(header, header.continuesData() ? dataEnd : header.getBase(this.fragment), end);
            }
            this.measuredDataEnd = dataEnd;
            this.measuredEnd = end;
        }
        return this.measuredDataEnd;
    }

    private long measureData(TrackFragmentHeader header, long base, long end) throws IOException {
        if (this.measuredRun == null) this.measuredRun = new TrackRun(this.reader);
        TrackRun run = this.measuredRun;
        long dataEnd = base;
        long next;
        for (long child = header.getRuns(); this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            if (this.reader.getType() != BoxTypes.TRUN || !run.read(header.getDefaults())) continue;
            if (run.hasDataOffset()) dataEnd = base + run.getDataOffset();
            if (run.isSizeConstant()) {
                dataEnd += run.size() * header.getDefaults().size();
            } else {
                for (int i = 0; i < run.size(); i++) dataEnd += run.getSize(i);
            }
        }
        return dataEnd;
    }

    /**
     * If the fragment has no more samples of the track behind the current one.
     */
    boolean isLast() throws IOException {
        if (this.nextSample < this.runSize) return false;
        for (long child = this.nextRun; this.reader.readChild(child, this.runsEnd); child = this.reader.getDataEnd()) {
            if (this.reader.getType() == BoxTypes.TRUN) return false;
        }
        return !this.header.find(this.nextTrackFragment, this.fragmentEnd, this.track);
    }

    /**
     * How many samples of the track the fragment has in front of the current one, without the ones that {@link #skipConstantRun()} left out.<br>
     * {@link FragmentSearch} remembers samples by this number, and {@link SampleReader} finds them again with it. So both have to call {@link #skipConstantRun()} for exactly the same samples,
     * otherwise a seek ends up at another one.
     */
    int getIndex() {
        return this.index;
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
     * When the current sample gets shown, in ticks of the track.
     */
    long getTime() {
        return this.time;
    }

    /**
     * Duration of the current sample in ticks of the track.
     */
    long getDuration() {
        return this.duration;
    }

    /**
     * Number of the sample entry, starting with 1.
     */
    int getDescription() {
        return this.description;
    }

    boolean isKeyFrame() {
        return (this.flags & NO_KEY_FRAME_FLAG) == 0;
    }

    /**
     * When the sample behind the current one gets decoded, in ticks of the track. At the end of the fragment, the next one goes on there.
     */
    long getNextTime() {
        return this.nextTime;
    }

    /**
     * Where the movie fragment ends.
     */
    long getEnd() {
        return this.fragmentEnd;
    }

    /**
     * Leaves out the rest of the current run if all of its samples are the same. Has to be called if one of them can't get played, because the others can't either
     * then, and there can be billions of them.<br>
     * Never call it in any other case if somebody uses {@link #getIndex()}. It changes the index of all samples behind it, so the ones that got found by a search wouldn't be the same anymore.
     */
    void skipConstantRun() {
        if (!this.run.isSizeConstant() || !this.run.isDurationConstant()) return;
        this.nextTime = Math.min(RunTable.MAX_SUM, this.nextTime + (this.runSize - this.nextSample) * this.defaults.duration());
        this.nextSample = this.runSize;
        this.nextPcmOffset = 0;
    }

}
