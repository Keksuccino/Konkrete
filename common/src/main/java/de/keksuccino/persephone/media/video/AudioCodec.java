package de.keksuccino.persephone.media.video;

import org.jetbrains.annotations.NotNull;

/**
 * The supported codecs for the sound of a video.
 */
public enum AudioCodec {

    /** Every packet needs the one before it, and with normal settings, none is longer than this. */
    VORBIS("Vorbis", 100),
    /** RFC 7845, section 4.6. */
    OPUS("Opus", 80),
    /** The data of a frame can start in frames before it (the bit reservoir). With the lowest bitrates, that can be almost 30 frames. */
    MP3("MP3", 750),
    FLAC("FLAC", 0),
    /** Sound that isn't compressed. Files store it in many different ways, and the demuxers and the decoder support all common ones. */
    PCM("PCM", 0),
    /** A packet has up to 48 ms and overlaps with the one before it. */
    AC3("AC-3", 50),
    /** The extended version of AC-3, which sounds better with low bitrates. Its packets are as long as the ones of AC-3, but they can use samples of the last two. */
    EAC3("E-AC-3", 110);

    @NotNull
    private final String displayName;
    private final long preRollNanos;

    AudioCodec(@NotNull String displayName, int preRollMillis) {
        this.displayName = displayName;
        this.preRollNanos = preRollMillis * 1_000_000L;
    }

    /**
     * The name like people know it.
     */
    @NotNull
    public String getDisplayName() {
        return this.displayName;
    }

    /**
     * How much sound in front of a position has to get decoded too, until everything from that position on sounds right. 0 if every packet is independent of the others.
     */
    public long getPreRollNanos() {
        return this.preRollNanos;
    }

}
