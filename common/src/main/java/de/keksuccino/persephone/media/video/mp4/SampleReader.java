package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.Packet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Goes through the samples of one track, one after the other, without reading their data: first the ones in the header of the file, then the ones in its movie fragments. Samples that can't get played
 * are left out.<br>
 * Every {@link #step()} only does a small part of the work until a sample is found, and {@link #isBefore(SampleReader)} works at any time. So somebody who reads several tracks in the order of the
 * file never has to look for the next sample of one track, which can be far away, while the others still have some in front of it.<br>
 * When a read fails, the same step can get called again.<br>
 * For PCM, a sample is one {@link PcmPiece} everywhere in this class.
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
    /** The current sample of the header, NULL for all other codecs. */
    @Nullable
    private final PcmPiece pcm;

    /** Number of the next sample in the header. */
    private int sample;
    /** Where the next piece starts in this sample. Only for PCM. */
    private long pcmOffset;
    private boolean inHeader;
    /** The movie fragment that gets read, or the position of the next box that could be one. */
    private long fragment;
    private boolean fragmentOpen;
    private long fragmentTime;
    /** The first sample of the current fragment that counts, see {@link SamplePosition#index()}. */
    private int firstIndex;
    /** NULL if nobody needs the pauses of the track. */
    @Nullable
    private final FragmentPauses pauses;
    /** The pause that the last {@link #step()} found. */
    @Nullable
    private Packet pause;

    // The current sample
    private boolean ready;
    private long position;
    private long size;
    private long time;
    private long duration;
    private boolean keyFrame;
    private int description;

    /**
     * @param pauses Only for audio, and only if nobody reads the video together with it. Otherwise NULL.
     */
    SampleReader(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull MediaTrack track, @Nullable FragmentFinder fragments, @Nullable FragmentPauses pauses) {
        this.reader = reader;
        this.track = track;
        this.pauses = pauses;
        this.samples = track.getSamples();
        this.fragments = fragments;
        this.fragmentReader = new FragmentReader(reader, movie, track.getBox().getNumber());
        this.firstFragment = movie.getFirstFragment();
        int pcmFrameSize = track.getBox().getPcmFrameSize();
        this.pcm = (pcmFrameSize > 0) ? new PcmPiece(pcmFrameSize) : null;
        this.moveTo(SamplePosition.inHeader(0));
    }

    void moveTo(@NotNull SamplePosition position) {
        this.ready = false;
        this.inHeader = position.isInHeader();
        this.sample = position.sample();
        this.pcmOffset = 0;
        this.fragment = position.fragment();
        this.fragmentOpen = false;
        this.fragmentTime = position.fragmentTime();
        this.firstIndex = position.index();
        this.pause = null;
        if (this.pauses != null) this.pauses.moveTo();
    }

    /**
     * Goes on with looking for the next sample. Only allowed if there is neither a current sample nor the end of the track.
     */
    void step() throws IOException {
        this.pause = null;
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
            if (this.pcm != null) this.choosePcmPiece(this.pcm, samples);
            this.keyFrame = samples.isKeyFrame();
            this.description = samples.getDescription();
            this.ready = true;
            return;
        }
        if (this.fragments != null) this.fragmentTime = samples.getDecodingTime(samples.getCount());
        this.fragment = (this.fragments != null) ? this.firstFragment : FINISHED;
        this.inHeader = false;
    }

    private void choosePcmPiece(PcmPiece piece, SampleTable samples) throws IOException {
        // The end of a file that is cut off must not cost more than what is missing
        long stored = (this.reader.getEnd() - this.position) / this.size;
        piece.choose(this.pcmOffset, this.size, this.duration, Math.min(stored, samples.countEqualSamples(piece.getMaxSamples(this.size))));
        this.position += this.pcmOffset;
        this.time += piece.delay;
        this.size = piece.size;
        this.duration = piece.duration;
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
            this.description = fragment.getDescription();
            this.ready = true;
            return;
        }
        // Before anything changes, because it can fail
        if (this.pauses != null && fragment.getIndex() < 0) this.pause = this.pauses.addFragment(this.fragment);
        this.fragment = fragment.getEnd();
        this.fragmentTime = fragment.getNextTime();
        this.fragmentOpen = false;
        this.firstIndex = 0;
    }

    /**
     * Returns an empty packet if the last {@link #step()} found out that the track has a pause, see {@link FragmentPauses}. Otherwise NULL.
     */
    @Nullable
    Packet getPause() {
        return this.pause;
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
        if (this.pauses != null) this.pauses.addSample(this.time + this.duration);
        if (!this.inHeader) return;
        this.sample += (this.pcm != null) ? this.pcm.samples : 1;
        this.pcmOffset = (this.pcm != null) ? this.pcm.nextOffset : 0;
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
        if (!this.inHeader) return this.fragmentReader.isLast();
        return this.sample + ((this.pcm != null) ? this.pcm.samples : 1) == this.samples.getCount();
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

    /**
     * Number of the sample entry of the current sample, starting with 1.
     */
    int getDescription() {
        return this.description;
    }

}
