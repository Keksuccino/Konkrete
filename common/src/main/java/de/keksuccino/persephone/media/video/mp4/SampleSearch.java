package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Finds the samples of a track that belong to a time. This has nothing to do with the position of the {@link SampleReader}, so a search that gets aborted by a failed read changes nothing.<br>
 * Only samples where decoding can start count: the key frames of video tracks, and all samples of others. All times are ticks of the track.
 */
final class SampleSearch {

    /** Normal videos never have more than a few hidden packets behind each other. */
    private static final int MAX_HIDDEN_SAMPLES = 32;
    /** Files without any key frame would have to get read completely to find the first one. */
    private static final int MAX_SAMPLES_BEFORE_KEY_FRAME = 1000;
    /** How far a search goes back until it gives up and takes the start of the track. Only matters for broken files, and for VP8 with more than half an hour between two key frames. */
    private static final int MAX_SEARCHED_SAMPLES = 1 << 16;
    private static final long NEVER = Long.MAX_VALUE;

    private final BoxReader reader;
    private final MediaTrack track;
    private final SampleTable samples;
    /** NULL if the file has no movie fragments. */
    @Nullable
    private final FragmentSearch fragments;
    /** The first sample where decoding can start. */
    @Nullable
    private Result first;
    /** The last sample that is in the file. */
    private int lastStored = Integer.MAX_VALUE;
    private boolean lastStoredKnown;

    SampleSearch(@NotNull BoxReader reader, @NotNull MediaTrack track, @Nullable FragmentSearch fragments) {
        this.reader = reader;
        this.track = track;
        this.samples = track.getSamples();
        this.fragments = fragments;
    }

    /**
     * Finds the last sample that is visible at the time or before it, or the first one if there is none before.
     *
     * @return NULL if the track has no samples at all.
     */
    @Nullable
    Result find(long time) throws IOException {
        Result result = null;
        if (this.fragments != null && time >= this.samples.findEnd()) result = this.fragments.find(time);
        if (result == null) result = this.findInHeader(time);
        return (result != null) ? result : this.findFirst();
    }

    /**
     * Returns the first sample of the track where decoding can start. If there is none, it's just the first one.
     */
    @Nullable
    Result findFirst() throws IOException {
        if (this.first == null) {
            if (this.samples.getCount() > 0) {
                int sample = this.track.isVideo() ? this.findFirstKeyFrame() : 0;
                long visibleTime = this.findVisibleTime(sample);
                this.first = new Result(SamplePosition.inHeader(sample), (visibleTime == NEVER) ? this.samples.getTime(sample) : visibleTime);
            } else if (this.fragments != null) {
                this.first = this.fragments.findFirst();
            }
        }
        return this.first;
    }

    @Nullable
    private Result findInHeader(long time) throws IOException {
        int sample = Math.min(this.samples.findSample(time), this.findLastStored());
        if (!this.track.isVideo()) return (sample >= 0) ? new Result(SamplePosition.inHeader(sample), this.samples.getTime(sample)) : null;
        for (int i = 0; i < MAX_SEARCHED_SAMPLES && sample >= 0; i++) {
            int keyFrame = this.track.hasReadableKeyFrames() ? sample : this.samples.findKeyFrame(sample);
            if (keyFrame < 0) return null;
            if (!this.needsCheck() || this.isKeyFrame(keyFrame)) {
                // A hidden key frame has its own time, but nothing after the picture before it is visible until the next sample that isn't hidden
                long visibleTime = this.findVisibleTime(keyFrame);
                if (visibleTime <= time && visibleTime != NEVER) return new Result(SamplePosition.inHeader(keyFrame), visibleTime);
            }
            // Reading the sample can be what finally tells where the file ends
            sample = Math.min(keyFrame - 1, this.findLastStored());
        }
        return null;
    }

    /**
     * Returns when something new gets visible with the sample or with the next ones.
     */
    private long findVisibleTime(int sample) throws IOException {
        if (!this.track.hasHiddenSamples()) return this.samples.getTime(sample);
        for (int i = 0; i < MAX_HIDDEN_SAMPLES && this.samples.load(sample + i); i++) {
            if (!this.track.isHidden(this.samples.getPosition(), this.samples.getSize())) return this.samples.getTime();
        }
        return NEVER;
    }

    private int findFirstKeyFrame() throws IOException {
        int keyFrame = this.samples.getFirstKeyFrame();
        if (!this.needsCheck()) return keyFrame;
        for (int i = 0; i < MAX_SAMPLES_BEFORE_KEY_FRAME; i++) {
            if (this.isKeyFrame(i)) return i;
        }
        return keyFrame;
    }

    /**
     * If the list of key frames isn't enough to know where decoding can start.
     */
    private boolean needsCheck() {
        return this.track.hasReadableKeyFrames() || this.track.getBox().hasSeveralDescriptions();
    }

    /**
     * If the sample is a key frame that can get played.
     */
    private boolean isKeyFrame(int sample) throws IOException {
        if (!this.samples.load(sample) || !this.track.isPlayable(this.samples.getPosition(), this.samples.getSize(), this.samples.getDescription())) return false;
        return this.track.isKeyFrame(this.samples.isKeyFrame(), this.samples.getPosition());
    }

    /**
     * Returns the last sample that is in the file. The header knows more than that if the file is cut off. Everything counts as long as nobody knows where the file ends.
     */
    private int findLastStored() throws IOException {
        long fileEnd = this.reader.getEnd();
        if (this.lastStoredKnown || fileEnd == Long.MAX_VALUE) return this.lastStored;
        if (this.samples.isCutOff(fileEnd)) {
            // Files store their samples in ascending order, at least in the parts that matter here
            int low = -1;
            int high = this.samples.getCount();
            while (high - low > 1) {
                int middle = (low + high) >>> 1;
                if (this.samples.load(middle) && this.samples.getSize() <= fileEnd - this.samples.getPosition()) {
                    low = middle;
                } else {
                    high = middle;
                }
            }
            this.lastStored = low;
        }
        this.lastStoredKnown = true;
        return this.lastStored;
    }

    /**
     * Returns when the last sample of the track ends. Movie fragments get searched up to the end of the file for that.
     */
    long findEnd() throws IOException {
        long end = (this.fragments != null) ? this.fragments.findEnd() : FragmentSearch.NOT_FOUND;
        return (end == FragmentSearch.NOT_FOUND) ? this.samples.findEnd() : end;
    }

    /**
     * @param time When the sample is visible. For hidden key frames, that's the time of the next sample that isn't hidden.
     */
    record Result(@NotNull SamplePosition position, long time) {
    }

}
