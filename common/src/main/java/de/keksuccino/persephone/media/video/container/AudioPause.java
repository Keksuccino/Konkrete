package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * Notices when a file has no audio for a while. Audio can end long before the video, or have long pauses. A demuxer that only reads the audio would go through a large part of the file then to find its
 * next packet, and in a video that still gets downloaded, it would wait for all of that.<br><br>
 *
 * So the demuxers also look at the times of the video on their way, without reading its data. When the video is far enough behind the last audio, they return an empty packet, see
 * {@link Demuxer#readPacket()}. All times are nanoseconds of the video.
 */
@ApiStatus.Internal
public final class AudioPause {

    /** How much later than the video that belongs to it the audio can be in the file. Normal files have everything in the order of its time, so that's a lot. */
    private static final long MAX_DELAY_NANOS = 3_000_000_000L;
    private static final long NONE = Long.MIN_VALUE;
    private static final byte[] EMPTY = new byte[0];

    /** The time of the last audio, or {@link #NONE}. It can be far ahead of the video that is next to it in the file. */
    private long audio = NONE;
    /** The time of the first video since then, or {@link #NONE}. */
    private long firstVideo = NONE;
    /** The time of the last video since then. */
    private long lastVideo;

    /**
     * Has to be called before the packets continue at another position.
     */
    public void reset() {
        this.audio = NONE;
        this.firstVideo = NONE;
    }

    /**
     * Has to be called for every audio packet.
     *
     * @param end When its sound ends. Being too early by the length of a packet doesn't matter.
     */
    public void addAudio(long end) {
        this.audio = end;
        this.firstVideo = NONE;
    }

    /**
     * Has to be called for the video packets between the audio, but not for every single one of them.
     *
     * @param time When the video packet gets shown.
     * @return An empty packet if it's clear that there is no audio before its time. NULL if the next audio can still belong to the time right after the last one.
     */
    @Nullable
    public Packet addVideo(long time) {
        if (this.firstVideo == NONE) {
            this.firstVideo = time;
            this.lastVideo = time;
            return null;
        }
        // A single wrong time in a broken file must not make a pause out of everything behind it
        long silentUntil = Math.min(this.lastVideo, time) - MAX_DELAY_NANOS;
        this.lastVideo = time;
        return (silentUntil > Math.max(this.firstVideo, this.audio)) ? new Packet(TrackType.AUDIO, silentUntil, 0, 0, true, EMPTY, 0, 0) : null;
    }

}
