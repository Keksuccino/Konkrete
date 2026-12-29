package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Goes through the samples of one track, one after the other, without reading their data: first the ones in the header of the file, then the ones in its movie fragments. Samples that can't get played are
 * left out.<br>
 * Every {@link #step()} only does a small part of the work until a sample is found, and {@link #isBefore(SampleReader)} works at any time. So somebody who reads several tracks in the order of the file
 * never has to look for the next sample of one track, which can be far away, while the others still have some in front of it.<br>
 * When a read fails, the same step can get called again.
 */
final class SampleReader {

    private static final long FINISHED = Long.MAX_VALUE;
    private static final long UNKNOWN_POSITION = -1;

    private final BoxReader reader;
    private final MediaTrack track;
    private final SampleTable samples;
    /** NULL if the file has no movie fragments. */
    @Nullable
    private final FragmentFinder fragments;
    private final FragmentReader fragmentReader;
    private final long firstFragment;

    /** Number of the next sample in the header. */
    private int sample;
    private boolean inHeader;
    /** The movie fragment that gets read, or the position of the next box that could be one. */
    private long fragment;
    private boolean fragmentOpen;
    private long fragmentTime;
    /** The first sample of the current fragment that counts, see {@link SamplePosition#index()}. */
    private int firstIndex;

    // The current sample
    private boolean ready;
    private long position;
    private long size;
    private long time;
    private long duration;
    private boolean keyFrame;

    SampleReader(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull MediaTrack track, @Nullable FragmentFinder fragments) {
        this.reader = reader;
        this.track = track;
        this.samples = track.getSamples();
        this.fragments = fragments;
        this.fragmentReader = new FragmentReader(reader, movie, track.getBox().getNumber());
        this.firstFragment = movie.getFirstFragment();
        this.moveTo(SamplePosition.inHeader(0));
    }

    void moveTo(@NotNull SamplePosition position) {
        this.ready = false;
        this.inHeader = position.isInHeader();
        this.sample = position.sample();
        this.fragment = position.fragment();
        this.fragmentOpen = false;
        this.fragmentTime = position.fragmentTime();
        this.firstIndex = position.index();
    }

    /**
     * Goes on with looking for the next sample. Only allowed if there is neither a current sample nor the end of the track.
     */
    void step() throws IOException {
        if (this.inHeader) {
            this.readFromHeader();
        } else if (this.fragmentOpen) {
            this.readFromFragment();
        } else {
            long fragment = this.fragments.findNext(this.fragment);
            if (fragment == FragmentFinder.NOT_FOUND) {
                this.fragment = FINISHED;
                return;
            }
            // Only the fragment that got asked for has samples in front of the start position
            if (fragment != this.fragment) this.firstIndex = 0;
            this.fragmentReader.open(fragment, this.fragmentTime);
            this.fragment = fragment;
            this.fragmentOpen = true;
        }
    }

    private void readFromHeader() throws IOException {
        SampleTable samples = this.samples;
        while (samples.load(this.sample)) {
            long position = samples.getPosition();
            if (!this.track.isPlayable(position, samples.getSize(), samples.getDescription())) {
                // The rest of the chunk is even further behind the end. And if all samples have the same size, none of them can be better, but there can be billions of them.
                boolean skipChunk = position >= this.reader.getEnd() || samples.isSizeConstant();
                this.sample = skipChunk ? samples.getChunkEnd() : this.sample + 1;
                continue;
            }
            this.position = position;
            this.size = samples.getSize();
            this.time = samples.getTime();
            this.duration = samples.getDuration();
            this.keyFrame = samples.isKeyFrame();
            this.ready = true;
            return;
        }
        if (this.fragments != null) this.fragmentTime = samples.getDecodingTime(samples.getCount());
        this.fragment = (this.fragments != null) ? this.firstFragment : FINISHED;
        this.inHeader = false;
    }

    private void readFromFragment() throws IOException {
        FragmentReader fragment = this.fragmentReader;
        while (fragment.next()) {
            // Exactly like the search does it, because the skipped ones have no index
            if (!this.track.isPlayable(fragment.getPosition(), fragment.getSize(), fragment.getDescription())) {
                fragment.skipConstantRun();
                continue;
            }
            if (fragment.getIndex() < this.firstIndex) continue;
            this.position = fragment.getPosition();
            this.size = fragment.getSize();
            this.time = fragment.getTime();
            this.duration = fragment.getDuration();
            this.keyFrame = fragment.isKeyFrame();
            this.ready = true;
            return;
        }
        this.fragment = fragment.getEnd();
        this.fragmentTime = fragment.getNextTime();
        this.fragmentOpen = false;
        this.firstIndex = 0;
    }

    /**
     * If there is a current sample.
     */
    boolean isReady() {
        return this.ready;
    }

    /**
     * If there are no more samples.
     */
    boolean isFinished() {
        return this.fragment == FINISHED;
    }

    /**
     * Leaves the current sample.
     */
    void advance() {
        this.ready = false;
        if (this.inHeader) this.sample++;
    }

    /**
     * Ends the track here.
     */
    void finish() {
        this.ready = false;
        this.inHeader = false;
        this.fragment = FINISHED;
    }

    /**
     * If the next sample is in front of the one of the other track in the file, or if it still could be.
     */
    boolean isBefore(@NotNull SampleReader other) {
        long fragment = this.inHeader ? SamplePosition.NO_FRAGMENT : this.fragment;
        long otherFragment = other.inHeader ? SamplePosition.NO_FRAGMENT : other.fragment;
        if (fragment != otherFragment) return fragment < otherFragment;
        return (this.ready ? this.position : UNKNOWN_POSITION) < (other.ready ? other.position : UNKNOWN_POSITION);
    }

    /**
     * If the current sample is the last one in the header or in its movie fragment. A sample that isn't can't be the last one of the track.
     */
    boolean isLastInPart() throws IOException {
        return this.inHeader ? this.sample == this.samples.getCount() - 1 : this.fragmentReader.isLast();
    }

    /**
     * If the current sample is the last one of the track. In files with movie fragments, that has to look at the start of the next ones.
     */
    boolean isLast() throws IOException {
        boolean last = this.isLastInPart();
        if (!last || this.fragments == null) return last;
        return !this.fragments.hasTrack(this.inHeader ? this.firstFragment : this.fragmentReader.getEnd(), this.track.getBox().getNumber());
    }

    /**
     * Position of the data in the file.
     */
    long getPosition() {
        return this.position;
    }

    /**
     * Always small enough for an array.
     */
    int getSize() {
        return (int) this.size;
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

    boolean isKeyFrame() {
        return this.keyFrame;
    }

}
