package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.container.AudioPacketLengths;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.mp4.SampleSearch.Result;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Turns the samples of one track into packets with the times that the edit list gives them. What the edit list leaves out has to get decoded too in many cases, so it isn't just missing here:
 * <ul>
 *     <li>Video before the start gets negative times. If there is something else in front of it, like a delay, it gets the time of the picture that comes after it, so it's never visible.</li>
 *     <li>Audio before the start also gets negative times, or it gets cut off with the discard padding.</li>
 * </ul>
 * This also repairs the times of audio in files with a movie fragment for every sample. Some programs already write the sample before they know its duration. Then the duration is 0, and the time of the
 * sample is the one where it should end.
 */
final class PacketReader {

    /** Audio starts to sound right after some packets. That's what Opus needs, and more than enough for other codecs. */
    private static final long PRE_ROLL_NANOS = 80_000_000L;
    /** At the start of a cut track, more doesn't cost anything that matters, and it gives the same samples as decoding everything. */
    private static final long START_PRE_ROLL_NANOS = 1_000_000_000L;
    private static final long NO_TIME = Long.MAX_VALUE;
    /** Some files have times that are rounded to milliseconds. */
    private static final long MAX_ROUNDING_ERROR = 1_000_000L;

    private final BoxReader reader;
    private final MediaTrack track;
    private final EditList edits;
    private final SampleReader samples;
    private final SampleSearch search;
    /** NULL for video. */
    @Nullable
    private final AudioPacketLengths audioLengths;
    /** The first bytes of the last audio packet. The length of the next one can depend on it. */
    private final byte[] previousStart = new byte[2];
    private int previousSize;
    /** Where the last audio packet ended in the media, or {@link #NO_TIME} after going to another position. */
    private long previousEnd = NO_TIME;
    /** If the reader still has to go to the target. */
    private boolean moving = true;
    /** In nanoseconds of the video. */
    private long target = Long.MIN_VALUE;

    /**
     * Starts at the first packet that is needed to play the track from the start.
     *
     * @param audio NULL if the track isn't an audio track.
     */
    PacketReader(@NotNull BoxReader reader, @NotNull Movie movie, @NotNull MediaTrack track, @Nullable FragmentFinder fragments, @Nullable AudioTrackInfo audio) {
        this.reader = reader;
        this.track = track;
        this.edits = track.getEdits();
        this.samples = new SampleReader(reader, movie, track, fragments);
        this.search = new SampleSearch(reader, track, (fragments != null) ? new FragmentSearch(reader, movie, track, fragments) : null);
        this.audioLengths = (audio != null) ? new AudioPacketLengths(audio) : null;
    }

    /**
     * Returns the last key frame of a video track at or before the time, or the first one that is needed to play the track if there is none before.
     *
     * @return NULL if the track has no samples at all.
     */
    @Nullable
    Result findKeyFrame(long time) throws IOException {
        return this.search.find(Math.max(this.track.toTicks(time), this.getStart(0)));
    }

    /**
     * Returns when the picture of a key frame appears, in nanoseconds of the video.
     */
    long getTime(@NotNull Result keyFrame) {
        return this.edits.toPlayTime(this.track.toNanos(keyFrame.time()));
    }

    /**
     * Where the edit list starts, in ticks of the track.
     *
     * @param preRoll How much earlier it should be.
     */
    private long getStart(long preRoll) {
        return MediaTime.toTicks(Math.max(0, this.edits.getStart() - preRoll), this.track.getBox().getTimeScale());
    }

    /**
     * Goes to a sample.
     */
    void moveTo(@NotNull Result sample) {
        this.moveTo(sample.position());
    }

    /**
     * Goes to a place so far before the time that everything is right from there on. The place only gets searched once somebody reads from the track.
     */
    void moveTo(long time) {
        this.target = time;
        this.moving = true;
    }

    /**
     * Has to be called before anything else after moving.
     */
    void prepare() throws IOException {
        if (!this.moving) return;
        long wanted = this.getStart(this.track.isVideo() ? 0 : START_PRE_ROLL_NANOS);
        if (this.target > PRE_ROLL_NANOS) wanted = Math.max(wanted, this.track.toTicks(this.target - (this.track.isVideo() ? 0 : PRE_ROLL_NANOS)));
        // Without a cut at the start, everything counts, even if decoding can't start there
        Result sample = (wanted <= 0) ? null : this.search.find(wanted);
        if (sample != null) {
            this.moveTo(sample);
        } else {
            this.moveTo(SamplePosition.inHeader(0));
        }
    }

    private void moveTo(SamplePosition position) {
        this.samples.moveTo(position);
        this.previousSize = 0;
        this.previousEnd = NO_TIME;
        this.moving = false;
    }

    /**
     * See {@link SampleReader#isBefore(SampleReader)}.
     */
    boolean isBefore(@NotNull PacketReader other) {
        return this.samples.isBefore(other.samples);
    }

    /**
     * See {@link SampleReader#isReady()}.
     */
    boolean isReady() {
        return this.samples.isReady();
    }

    /**
     * See {@link SampleReader#isFinished()}.
     */
    boolean isFinished() {
        return this.samples.isFinished();
    }

    /**
     * See {@link SampleReader#step()}.
     */
    void step() throws IOException {
        this.samples.step();
    }

    /**
     * Reads the current sample and leaves it. If a read fails, it stays the current one.
     *
     * @return NULL if nothing of the sample gets played.
     */
    @Nullable
    Packet read() throws IOException {
        long mediaTime = this.track.toNanos(this.samples.getTime());
        int part = this.edits.findPart(mediaTime);
        if (mediaTime >= this.edits.getEnd(part)) {
            // Behind the last part
            this.samples.finish();
            return null;
        }
        long mediaEnd = mediaTime + this.track.toNanos(this.samples.getDuration());
        // Audio between two parts isn't needed for decoding. Pictures are, because later ones can depend on them.
        boolean needed = this.track.isVideo() || part == 0 || mediaEnd > this.edits.getStart(part);
        byte[] data = needed ? this.reader.readBytes(this.samples.getPosition(), this.samples.getSize()) : null;
        // The position was fine, so the source only found out now that the file is shorter
        if (needed && data == null) this.reader.setLimit(this.samples.getPosition() + this.samples.getSize() - 1);
        Packet packet = null;
        if (data == null) this.previousSize = 0;
        if (data != null) packet = this.track.isVideo() ? this.createVideoPacket(data, mediaTime, mediaEnd, part) : this.createAudioPacket(data, mediaTime, mediaEnd, part);
        this.samples.advance();
        return packet;
    }

    private Packet createVideoPacket(byte[] data, long mediaTime, long mediaEnd, int part) {
        long time = this.edits.toPlayTime(mediaTime);
        long end = this.edits.toPlayTime(Math.min(mediaEnd, this.edits.getEnd(part)));
        return new Packet(this.track.getType(), time, end - time, 0, this.track.isKeyFrame(this.samples.isKeyFrame(), data, data.length), data, 0, data.length);
    }

    private Packet createAudioPacket(byte[] data, long sampleTime, long mediaEnd, int part) throws IOException {
        // Without a duration, the time can be the one of the end. That's the case if the packet fits exactly into the gap in front of it
        boolean shifted = sampleTime == mediaEnd && this.previousEnd < sampleTime && Math.abs(sampleTime - this.previousEnd - this.findPacketDuration(data)) <= MAX_ROUNDING_ERROR;
        long mediaTime = shifted ? this.previousEnd : sampleTime;
        long start = this.edits.getStart(part);
        long playedEnd = Math.min(mediaEnd, this.edits.getEnd(part));
        long duration = mediaEnd - mediaTime;
        // The last packet is often longer than its sample, because encoders always need a full one
        if (playedEnd < mediaEnd || this.samples.isLastInPart()) {
            long length = this.findPacketDuration(data);
            if (length > duration && (playedEnd < mediaEnd || this.samples.isLast())) duration = length;
        }
        long discardPadding = Math.max(0, mediaTime + duration - playedEnd);
        // Everything before 0 is never audible, so only audio that starts later needs this
        if (mediaTime < start && this.edits.getTime(part) > 0) discardPadding = -Math.min(duration, start - mediaTime);
        // Only here, nothing can fail anymore
        this.previousEnd = mediaEnd;
        this.previousSize = Math.min(this.previousStart.length, data.length);
        System.arraycopy(data, 0, this.previousStart, 0, this.previousSize);
        return new Packet(this.track.getType(), this.edits.getTime(part) + mediaTime - start, duration, discardPadding, true, data, 0, data.length);
    }

    /**
     * Returns how much audio the decoder gives for a packet, in nanoseconds, or 0 if nobody knows it.
     */
    private long findPacketDuration(byte[] data) {
        int sampleRate = this.audioLengths.getSampleRate();
        if (sampleRate == 0) return 0;
        this.audioLengths.moveTo(false);
        if (this.previousSize > 0) this.audioLengths.next(this.previousStart, 0, this.previousSize);
        return MediaTime.toNanos(this.audioLengths.next(data, 0, data.length), sampleRate);
    }

    /**
     * Returns when the track is over, in nanoseconds of the video. See {@link SampleSearch#findEnd()}.
     */
    long findEnd() throws IOException {
        return this.edits.getPlayEnd(this.track.toNanos(this.search.findEnd()));
    }

}
