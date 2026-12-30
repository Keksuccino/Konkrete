package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * A track that gets played, with everything that is needed to find its samples and their times.
 */
final class MediaTrack {

    /** Several times as much as an uncompressed 1440p picture. */
    static final int MAX_SAMPLE_SIZE = 32 * 1024 * 1024;
    /** Several times as much as the longest text that a sample can have. */
    private static final int MAX_SUBTITLE_SIZE = 1024 * 1024;

    private final BoxReader reader;
    private final TrackBox box;
    private final TrackType type;
    private final SampleTable samples;
    private final EditList edits;
    /** The start of the last sample somebody asked about. */
    private final byte[] start = new byte[KeyFrames.MAX_START_SIZE];
    private final byte[] end = new byte[1];

    MediaTrack(@NotNull BoxReader reader, @NotNull TrackBox box, @NotNull TrackType type, @NotNull SampleTable samples, @NotNull EditList edits) {
        this.reader = reader;
        this.box = box;
        this.type = type;
        this.samples = samples;
        this.edits = edits;
    }

    @NotNull
    TrackBox getBox() {
        return this.box;
    }

    boolean isVideo() {
        return this.type == TrackType.VIDEO;
    }

    boolean isSubtitles() {
        return this.type == TrackType.SUBTITLES;
    }

    @NotNull
    TrackType getType() {
        return this.type;
    }

    /**
     * The samples that the header of the file describes.
     */
    @NotNull
    SampleTable getSamples() {
        return this.samples;
    }

    @NotNull
    EditList getEdits() {
        return this.edits;
    }

    /**
     * Converts ticks of the track to nanoseconds of the media.
     */
    long toNanos(long ticks) {
        return MediaTime.toNanos(ticks, this.box.getTimeScale());
    }

    /**
     * Returns the last tick of the track that isn't played after the time.
     */
    long toTicks(long playTimeNanos) {
        long playTime = Math.max(-MediaTime.MAX_NANOS, Math.min(MediaTime.MAX_NANOS, playTimeNanos));
        return MediaTime.toTicks(this.edits.toMediaTime(playTime), this.box.getTimeScale());
    }

    /**
     * Returns how long the track is, as far as the header of the file knows it. In nanoseconds of the video.
     */
    long getDurationNanos() throws IOException {
        return this.edits.getPlayEnd(this.toNanos((this.box.getDuration() > 0) ? this.box.getDuration() : this.samples.findEnd()));
    }

    /**
     * If decoding can start at a sample.
     *
     * @param marked What the file says.
     * @param data The whole sample, or at least its start, see {@link KeyFrames}.
     */
    boolean isKeyFrame(boolean marked, byte @NotNull [] data, int size) {
        if (!this.isVideo()) return true;
        return (marked || this.hasUnusableMarks()) && KeyFrames.isPossible(this.box.getDescription().getVideoCodec(), data, size);
    }

    /**
     * Like {@link #isKeyFrame(boolean, byte[], int)}, but only reads the start of the sample if it's needed.
     *
     * @param position Where the data of the sample starts.
     * @param size Size of the sample.
     */
    boolean isKeyFrame(boolean marked, long position, long size) throws IOException {
        if (!this.isVideo()) return true;
        if (!marked && !this.hasUnusableMarks()) return false;
        int startSize = (int) Math.min(size, KeyFrames.getStartSize(this.box.getDescription().getVideoCodec()));
        return this.read(position, this.start, startSize) && this.isKeyFrame(marked, this.start, startSize);
    }

    /**
     * If samples can be key frames even if the file says that they aren't. Some programs write wrong ones for VP8.
     */
    boolean hasUnusableMarks() {
        return this.box.getDescription().getVideoCodec() == VideoCodec.VP8;
    }

    /**
     * If a sample contains something that can get played. All others get left out.
     */
    boolean isPlayable(long position, long size, int description) throws IOException {
        return size > 0 && size <= (this.isSubtitles() ? MAX_SUBTITLE_SIZE : MAX_SAMPLE_SIZE) && position < this.reader.getEnd() && size <= this.reader.getEnd() - position && this.box.isPlayable(description);
    }

    /**
     * If {@link #isHidden(long, long)} can be true for some samples.
     */
    boolean hasHiddenSamples() {
        VideoCodec codec = this.box.getDescription().getVideoCodec();
        return codec != null && codec.hasHiddenPackets();
    }

    /**
     * If a sample is a video packet that doesn't show a picture, see {@link VideoCodec#isHidden(byte, byte)}, or one whose end is missing.
     */
    boolean isHidden(long position, long size) throws IOException {
        if (!this.hasHiddenSamples()) return false;
        VideoCodec codec = this.box.getDescription().getVideoCodec();
        if (!this.read(position, this.start, 1)) return true;
        // Large packets don't fit into the read ahead buffer of the source, so the last byte only gets read if it matters
        if (!codec.isHidden(this.start[0], (byte) 0)) return false;
        return !this.read(position + size - 1, this.end, 1) || codec.isHidden(this.start[0], this.end[0]);
    }

    /**
     * Reads a part of a sample.
     *
     * @return FALSE if the file ends before. If nobody knew that yet, everybody does from then on. Broken files can have billions of samples behind their end.
     */
    private boolean read(long position, byte[] target, int size) throws IOException {
        int count = this.reader.read(position, target, 0, size);
        if (count == size) return true;
        if (position + count < this.reader.getEnd()) this.reader.setLimit(position + count);
        return false;
    }

}
