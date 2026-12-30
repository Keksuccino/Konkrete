package de.keksuccino.persephone.media.video.mp3;

import org.jetbrains.annotations.NotNull;

/**
 * What containers need to know about MP3 packets without decoding them.<br><br>
 *
 * All methods need the real size of the packet, but the array can end earlier. The first 4 bytes are enough for a normal packet, which is exactly one frame. Packets with several frames, or with other
 * data in front of the frame, need all of their bytes. Otherwise only the frames whose header is there count.
 */
public final class Mp3Packets {

    /** More frames in one packet get ignored. It decides about the size of the arrays for the samples. */
    static final int MAX_FRAMES = 8;

    private Mp3Packets() {
    }

    /**
     * Tells how many samples per channel a packet has, all of its frames together. The decoder gives the same number, also if the sound of a frame is broken and gets replaced with silence. It's only
     * different for packets with another sample rate than the track, because these get converted.
     *
     * @return 0 if there is no complete frame in the packet.
     */
    public static int getSamples(byte @NotNull [] data, int offset, int size) {
        int end = offset + size;
        int samples = 0;
        int position = FrameFinder.find(data, offset, end);
        for (int i = 0; (i < MAX_FRAMES) && (position >= 0); i++) {
            samples += FrameHeader.getSamples(FrameFinder.getHeader(data, position));
            position = FrameFinder.find(data, position + FrameFinder.getLength(data, position, end), end);
        }
        return samples;
    }

    /**
     * Samples per second of the first frame, or 0 if there is no complete frame in the packet.
     */
    public static int getSampleRate(byte @NotNull [] data, int offset, int size) {
        int position = FrameFinder.find(data, offset, offset + size);
        return (position < 0) ? 0 : FrameHeader.getSampleRate(FrameFinder.getHeader(data, position));
    }

    /**
     * Number of channels of the first frame, 1 or 2, or 0 if there is no complete frame in the packet.
     */
    public static int getChannels(byte @NotNull [] data, int offset, int size) {
        int position = FrameFinder.find(data, offset, offset + size);
        return (position < 0) ? 0 : FrameHeader.getChannels(FrameFinder.getHeader(data, position));
    }

    /**
     * If the packet is a frame of Layer I or II. These are other codecs (MP1 and MP2) with the same header, and containers don't always tell the difference.
     */
    public static boolean isOtherLayer(byte @NotNull [] data, int offset, int size) {
        return (size >= FrameHeader.SIZE) && FrameHeader.isOtherLayer(FrameFinder.getHeader(data, offset));
    }

}
