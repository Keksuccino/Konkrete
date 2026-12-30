package de.keksuccino.persephone.media.video.ac3;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What containers need to know about AC-3 without decoding it. AC-3 has no setup data, but every frame tells its format in its first 7 bytes (sections 4.3.1 and 4.3.2 of the specification). A packet
 * normally has exactly one frame.<br><br>
 *
 * In all methods, {@code size} is the real size of the packet. It's enough if only its first {@link #HEADER_SIZE} bytes are in the array, as long as the packet doesn't have more than one frame.
 */
public final class Ac3Packets {

    /** Samples per channel of a frame: 6 blocks with 256 new samples each. */
    public static final int FRAME_SAMPLES = 1536;
    /** How many bytes at the start of a frame these methods need. */
    public static final int HEADER_SIZE = 7;
    /** Everything behind that many frames in one packet gets ignored. */
    static final int MAX_FRAMES = 8;
    /** The lowest of all sample rates. */
    static final int MIN_SAMPLE_RATE = 32000;

    private static final int SYNC_WORD = 0x0B77;
    /** bsid, the version of the format. Decoders have to refuse everything above 8 (section 4.4.2.1). */
    private static final int MAX_VERSION = 8;
    /** Every version from this one on is E-AC-3. */
    private static final int FIRST_EXTENDED_VERSION = 11;
    private static final int[] SAMPLE_RATES = { 48000, 44100, MIN_SAMPLE_RATE };
    /** Kilobits per second (table 4.13). */
    private static final short[] BITRATES = { 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 448, 512, 576, 640 };

    private Ac3Packets() {
    }

    /**
     * Tells how many samples per channel the decoder gives for a packet. The number is also right for packets that are damaged behind the header. If such a packet has only one frame, the decoder
     * gives no samples for it.
     *
     * @return 0 if the packet doesn't start with a complete frame.
     */
    public static int getSamples(byte @NotNull [] data, int offset, int size) {
        int frames = 0;
        int position = 0;
        while (frames < MAX_FRAMES) {
            int frameSize = getFrameSize(data, offset + position, size - position);
            if (frameSize == 0) break;
            position += frameSize;
            frames++;
        }
        return frames * FRAME_SAMPLES;
    }

    /**
     * Returns the samples per second of the first frame, or 0 if the packet doesn't start with a complete frame.
     */
    public static int getSampleRate(byte @NotNull [] data, int offset, int size) {
        if (getFrameSize(data, offset, size) == 0) return 0;
        return SAMPLE_RATES[(data[offset + 4] >> 6) & 3];
    }

    /**
     * Returns the number of channels of the first frame, including the one for low frequencies, or 0 if the packet doesn't start with a complete frame.
     */
    public static int getChannels(byte @NotNull [] data, int offset, int size) {
        if (getFrameSize(data, offset, size) == 0) return 0;
        // acmod is in the highest 3 bits. After that come the fields that only some modes have, and then lfeon
        int bits = data[offset + 6] & 0xFF;
        ChannelMode mode = ChannelMode.of(bits >> 5);
        int extraBits = (mode.hasCenterLevel() ? 2 : 0) + (mode.hasSurroundLevel() ? 2 : 0) + ((mode == ChannelMode.STEREO) ? 2 : 0);
        return mode.channels + ((bits >> (4 - extraBits)) & 1);
    }

    /**
     * Tells if the packet only looks like AC-3 and has a format that {@link Ac3Decoder} doesn't support. All of them use the same sync word, and the version is at the same position.<br><br>
     *
     * E-AC-3 (annex E of the specification) is a different format. The versions 9 and 10 are not in the specification, except for the sentence that decoders must not decode them. So nobody can look up
     * how they work.
     *
     * @return Name of the format, or NULL if it's normal AC-3 or something else.
     */
    @Nullable
    public static String findOtherFormat(byte @NotNull [] data, int offset, int size) {
        if (!hasSyncWord(data, offset, size)) return null;
        int version = getVersion(data, offset);
        if (version <= MAX_VERSION) return null;
        return (version < FIRST_EXTENDED_VERSION) ? ("AC-3 version " + version) : "E-AC-3";
    }

    /**
     * Returns the size of the frame at the offset in bytes.
     *
     * @param size Number of bytes from the offset to the end of the packet.
     * @return 0 if there is no AC-3 frame, or if it isn't complete.
     */
    static int getFrameSize(byte @NotNull [] data, int offset, int size) {
        if (!hasSyncWord(data, offset, size) || (getVersion(data, offset) > MAX_VERSION)) return 0;
        int rateCode = (data[offset + 4] >> 6) & 3;
        int sizeCode = data[offset + 4] & 0x3F;
        if ((rateCode >= SAMPLE_RATES.length) || ((sizeCode >> 1) >= BITRATES.length)) return 0;
        // See table 4.13. All sizes are even. With 44.1 kHz, the exact size would be between two of them, so encoders switch between both, and the lowest bit of the code tells which one it is
        int words = ((BITRATES[sizeCode >> 1] * 1000) * (FRAME_SAMPLES / 16)) / SAMPLE_RATES[rateCode];
        if (SAMPLE_RATES[rateCode] == 44100) words += sizeCode & 1;
        return ((2 * words) <= size) ? (2 * words) : 0;
    }

    /**
     * If there can be frames with this sample rate.
     */
    static boolean isSampleRate(int sampleRate) {
        for (int rate : SAMPLE_RATES) {
            if (rate == sampleRate) return true;
        }
        return false;
    }

    private static boolean hasSyncWord(byte @NotNull [] data, int offset, int size) {
        return (size >= HEADER_SIZE) && (data[offset] == (byte) (SYNC_WORD >> 8)) && (data[offset + 1] == (byte) SYNC_WORD);
    }

    private static int getVersion(byte @NotNull [] data, int offset) {
        return (data[offset + 5] >> 3) & 0x1F;
    }

}
