package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * Collects the main data of the frames. All frames of a constant bitrate have the same size, but some moments of the sound need more data than others. So a frame can start to store its main data in the
 * unused rest of the frames before it (section 4.3.5). The headers and the side info of these frames don't count, only the main data is one continuous stream.
 */
final class BitReservoir {

    /** A frame can't go back further, because the number in the side info has 9 bits. */
    private static final int MAX_DISTANCE = 511;
    /** More main data can't belong to a frame. The length of every channel of a granule has 12 bits. */
    private static final int MAX_FRAME_DATA = (4 * 4095 + 7) / 8;

    /** The last bytes of the earlier frames, which end at {@link #MAX_DISTANCE}, and then the ones of the current frame. */
    private final byte[] data = new byte[MAX_DISTANCE + MAX_FRAME_DATA];
    /** How many bytes of the earlier frames are there, without the ones that these frames needed for themselves. */
    private int size;

    /**
     * Has to be called when the next frame doesn't follow directly after the last one, or when a frame got lost.
     */
    void clear() {
        this.size = 0;
    }

    /**
     * Gives the main data of a frame to a reader.
     *
     * @param distance How many bytes before the main data of the current frame it starts.
     * @param packet The array with the current frame.
     * @param offset Array index of the main data in the current frame, right behind the side info.
     * @param end Array index of the end of the frame.
     * @return False if the start of the data is missing. That's normal after a seek, until enough frames came. It's also a sign that a frame got lost if the data starts in front of the end of what the last
     *         frame needed, for example where files got cut and joined. Decoding it would only give loud noise. Frames never share data on purpose: FFmpeg and Apple's decoder don't play such frames
     *         either, only mpg123 does.
     */
    boolean read(@NotNull PacketBitReader reader, int distance, byte @NotNull [] packet, int offset, int end) {
        if (distance > this.size) return false;
        int length = Math.min(end - offset, MAX_FRAME_DATA);
        System.arraycopy(packet, offset, this.data, MAX_DISTANCE, length);
        reader.start(this.data, MAX_DISTANCE - distance, distance + length);
        return true;
    }

    /**
     * Keeps the unused main data of a frame for the next frames. Has to be called once for every frame, also for the ones that can't get decoded.
     *
     * @param distance How many bytes before the main data in this frame its own data starts.
     * @param frameData Number of bytes that belong to the frame itself.
     */
    void add(byte @NotNull [] packet, int offset, int end, int distance, int frameData) {
        int length = end - offset;
        int unused = (distance + length) - frameData;
        this.add(packet, offset, end);
        // If the frame needs more than there is, its side info is broken. Then nobody knows what is unused
        if (unused >= 0) this.size = Math.min(this.size, unused);
    }

    /**
     * Does the same for frames with broken side info. All of their data counts as unused.
     */
    void add(byte @NotNull [] packet, int offset, int end) {
        int length = Math.min(end - offset, MAX_DISTANCE);
        System.arraycopy(this.data, length, this.data, 0, MAX_DISTANCE - length);
        System.arraycopy(packet, end - length, this.data, MAX_DISTANCE - length, length);
        this.size = Math.min(MAX_DISTANCE, this.size + length);
    }

}
