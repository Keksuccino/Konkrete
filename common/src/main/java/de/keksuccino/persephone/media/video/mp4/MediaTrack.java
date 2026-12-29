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
    private static final int MAX_SAMPLE_SIZE = 32 * 1024 * 1024;

    private final BoxReader reader;
    private final TrackBox box;
    private final TrackType type;
    private final SampleTable samples;
    private final EditList edits;
    private final byte[] edges = new byte[2];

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
     * If decoding can start at a sample. Some programs write wrong key frames for VP8, but its packets tell it themselves (RFC 6386, section 9.1).
     *
     * @param marked What the file says.
     */
    boolean isKeyFrame(boolean marked, byte firstByte) {
        if (!this.isVideo()) return true;
        return this.hasReadableKeyFrames() ? (firstByte & 1) == 0 : marked;
    }

    /**
     * Like {@link #isKeyFrame(boolean, byte)}, but only reads the first byte if it's needed.
     *
     * @param position Where the data of the sample starts.
     */
    boolean isKeyFrame(boolean marked, long position) throws IOException {
        if (this.hasReadableKeyFrames() && !this.readEdge(position, 0)) return false;
        return this.isKeyFrame(marked, this.edges[0]);
    }

    /**
     * If the first byte of the samples decides if they are key frames.
     */
    boolean hasReadableKeyFrames() {
        return this.box.getDescription().getVideoCodec() == VideoCodec.VP8;
    }

    /**
     * If a sample contains something that can get played. All others get left out.
     */
    boolean isPlayable(long position, long size, int description) throws IOException {
        return size > 0 && size <= MAX_SAMPLE_SIZE && position < this.reader.getEnd() && size <= this.reader.getEnd() - position && this.box.isPlayable(description);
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
        if (!this.readEdge(position, 0)) return true;
        // Large packets don't fit into the read ahead buffer of the source, so the last byte only gets read if it matters
        if (!codec.isHidden(this.edges[0], (byte) 0)) return false;
        return !this.readEdge(position + size - 1, 1) || codec.isHidden(this.edges[0], this.edges[1]);
    }

    /**
     * Reads the first or the last byte of a sample.
     *
     * @return FALSE if the file ends before it. If nobody knew that yet, everybody does from then on. Broken files can have billions of samples behind their end.
     */
    private boolean readEdge(long position, int edge) throws IOException {
        if (this.reader.read(position, this.edges, edge, 1) == 1) return true;
        if (position < this.reader.getEnd()) this.reader.setLimit(position);
        return false;
    }

}
