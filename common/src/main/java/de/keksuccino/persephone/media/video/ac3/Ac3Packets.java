package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What containers need to know about AC-3 and E-AC-3 without decoding it. There is no setup data, but every frame tells its format in its first bytes (sections 4.3.1, 4.3.2 and E.1.2.2 of the
 * specification).<br><br>
 *
 * A packet of AC-3 normally has exactly one frame. The ones of E-AC-3 often have more:
 * <ul>
 *     <li>Frames can be shorter, and then there are up to 6 of them behind each other.</li>
 *     <li>Sound with more than 5.1 channels has a normal 5.1 mix, and behind it "dependent" frames with the other channels. Players with fewer speakers have to ignore those (section E.2.8.2), so the
 *     decoder does that too.</li>
 *     <li>There can also be other programs, like a description of what happens in a movie. They get ignored too.</li>
 * </ul>
 * E-AC-3 always starts with a frame of the main program, which can also be one of AC-3.<br><br>
 *
 * In all methods, {@code size} is the real size of the packet. The array can end earlier, but only what is in there counts then. The format of the first frame needs {@link #HEADER_SIZE} bytes.
 */
public final class Ac3Packets {

    /** How many bytes at the start of a frame these methods need. */
    public static final int HEADER_SIZE = 7;
    /** Samples per channel. Everything behind that many in one packet gets ignored. */
    static final int MAX_SAMPLES = 8 * 1536;
    /** The most channels that a program can have, together with its dependent frames (section E.2.8.2). */
    public static final int MAX_PROGRAM_CHANNELS = 16;
    /** The lowest of all sample rates. */
    static final int MIN_SAMPLE_RATE = 32000;
    /** What {@link #findFrame} returns if there is no other frame. */
    static final int NOT_FOUND = -1;

    private static final int SYNC_WORD = 0x0B77;
    /** bsid, the version of the format. The versions 0 to 8 are AC-3, and decoders have to refuse the ones that aren't in the specification (sections 4.4.2.1 and E.1.3.1.6). */
    private static final int MAX_VERSION = 8;
    private static final int MIN_EXTENDED_VERSION = 11;
    private static final int MAX_EXTENDED_VERSION = 16;
    private static final int[] SAMPLE_RATES = { 48000, 44100, MIN_SAMPLE_RATE };
    /** Kilobits per second (table 4.13). */
    private static final short[] BITRATES = { 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384, 448, 512, 576, 640 };
    /** The number of blocks for every numblkscod (table E.1.3). */
    private static final int[] BLOCKS = { 1, 2, 3, FrameReader.MAX_BLOCKS };
    /** The stream type of dependent frames (table E.1.1). */
    private static final int TYPE_DEPENDENT = 1;
    /** How many bytes of a dependent frame are needed to find its channel map. */
    private static final int CHANNEL_MAP_SIZE = 13;

    private Ac3Packets() {
    }

    /**
     * Tells how many samples per channel the decoder gives for a packet. The number is also right for packets that are damaged behind the header. If no frame of the packet is intact, the decoder gives
     * no samples for it.
     *
     * @return 0 if the packet doesn't have a complete frame.
     */
    public static int getSamples(byte @NotNull [] data, int offset, int size) {
        int end = offset + size;
        int samples = 0;
        for (int position = findFrame(data, offset, end); position != NOT_FOUND; position = findFrame(data, position + getFrameSize(data, position, end - position), end)) {
            int frameSamples = getFrameSamples(data, position);
            if ((samples + frameSamples) > MAX_SAMPLES) break;
            samples += frameSamples;
        }
        return samples;
    }

    /**
     * Returns the samples per second of the first frame, or 0 if the packet doesn't start with a complete frame.
     */
    public static int getSampleRate(byte @NotNull [] data, int offset, int size) {
        if (getFrameSize(data, offset, size) == 0) return 0;
        return SAMPLE_RATES[(data[offset + 4] >> 6) & 3];
    }

    /**
     * Returns the number of channels of the main program, including the one for low frequencies, or 0 if the packet doesn't have a complete frame. Channels that are only in dependent frames also count,
     * so the result can be higher than what the decoder uses.
     */
    public static int getChannels(byte @NotNull [] data, int offset, int size) {
        int end = offset + size;
        int position = findFrame(data, offset, end);
        if (position == NOT_FOUND) return 0;
        // Dependent frames can also replace channels of the frame before them, and those must not count twice
        int locations = getLocations(data, position);
        int frameSize = getFrameSize(data, position, end - position);
        while (true) {
            position += frameSize;
            frameSize = getFrameSize(data, position, end - position);
            if ((frameSize == 0) || !isExtended(data, position) || (((data[position + 2] >> 6) & 3) != TYPE_DEPENDENT)) return Math.min(MAX_PROGRAM_CHANNELS, ChannelMode.countChannels(locations));
            locations |= getDependentLocations(data, position);
        }
    }

    /**
     * Tells if the packet looks like AC-3, but has a version that {@link Ac3Decoder} doesn't support. The versions 9, 10 and everything above 16 are not in the specification, except for the sentence
     * that decoders must not decode them. So nobody can look up how they work.
     *
     * @return Name of the format, or NULL if it's supported or something else.
     */
    @Nullable
    public static String findOtherFormat(byte @NotNull [] data, int offset, int size) {
        if (!hasSyncWord(data, offset, size)) return null;
        int version = getVersion(data, offset);
        if (isSupported(version)) return null;
        return ((version > MAX_EXTENDED_VERSION) ? "E-AC-3 version " : "AC-3 version ") + version;
    }

    /**
     * Returns the size of the frame at the offset in bytes.
     *
     * @param size Number of bytes from the offset to the end of the packet.
     * @return 0 if there is no frame, or if it isn't complete.
     */
    static int getFrameSize(byte @NotNull [] data, int offset, int size) {
        if (!hasSyncWord(data, offset, size) || !isSupported(getVersion(data, offset))) return 0;
        int rateCode = (data[offset + 4] >> 6) & 3;
        // E-AC-3 once had half the sample rates with this code. The specification removed them, and never told how the bit allocation works then
        if (rateCode >= SAMPLE_RATES.length) return 0;
        int words;
        if (isExtended(data, offset)) {
            words = (((data[offset + 2] & 7) << 8) | (data[offset + 3] & 0xFF)) + 1;
        } else {
            int sizeCode = data[offset + 4] & 0x3F;
            if ((sizeCode >> 1) >= BITRATES.length) return 0;
            // See table 4.13. All sizes are even. With 44.1 kHz, the exact size would be between two of them, so encoders switch between both, and the lowest bit of the code tells which one it is
            words = ((BITRATES[sizeCode >> 1] * 1000) * ((FrameReader.MAX_BLOCKS * BlockSynthesis.BLOCK_SAMPLES) / 16)) / SAMPLE_RATES[rateCode];
            if (SAMPLE_RATES[rateCode] == 44100) words += sizeCode & 1;
        }
        return (((2 * words) >= HEADER_SIZE) && ((2 * words) <= size)) ? (2 * words) : 0;
    }

    /**
     * Finds the next frame of the main program, the only one that gets decoded.
     *
     * @param position The start of a frame. That one can also be the result.
     * @param end The end of the packet.
     * @return The start of the frame, or {@link #NOT_FOUND}.
     */
    static int findFrame(byte @NotNull [] data, int position, int end) {
        while (true) {
            int size = getFrameSize(data, position, end - position);
            if (size == 0) return NOT_FOUND;
            // The highest bit of strmtyp doesn't matter. The lowest one is set in dependent frames, and the main program has the substreamid 0
            if (!isExtended(data, position) || ((data[position + 2] & 0b01111000) == 0)) return position;
            position += size;
        }
    }

    /**
     * Returns the number of samples per channel of a frame that {@link #getFrameSize} accepted.
     */
    static int getFrameSamples(byte @NotNull [] data, int offset) {
        return BlockSynthesis.BLOCK_SAMPLES * (isExtended(data, offset) ? getBlocks((data[offset + 4] >> 4) & 3) : FrameReader.MAX_BLOCKS);
    }

    /**
     * Returns the number of blocks for a numblkscod of E-AC-3, 0 to 3.
     */
    static int getBlocks(int code) {
        return BLOCKS[code];
    }

    /**
     * If a frame has the format of E-AC-3.
     */
    static boolean isExtended(byte @NotNull [] data, int offset) {
        return getVersion(data, offset) >= MIN_EXTENDED_VERSION;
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

    /**
     * Returns the locations of the channels that a frame has, see {@link ChannelMode#getLocations(boolean)}.
     */
    private static int getLocations(byte @NotNull [] data, int offset) {
        if (isExtended(data, offset)) return ChannelMode.of((data[offset + 4] >> 1) & 7).getLocations((data[offset + 4] & 1) != 0);
        // acmod is in the highest 3 bits. After that come the fields that only some modes have, and then lfeon
        int bits = data[offset + 6] & 0xFF;
        ChannelMode mode = ChannelMode.of(bits >> 5);
        int extraBits = (mode.hasCenterLevel() ? 2 : 0) + (mode.hasSurroundLevel() ? 2 : 0) + ((mode == ChannelMode.STEREO) ? 2 : 0);
        return mode.getLocations(((bits >> (4 - extraBits)) & 1) != 0);
    }

    /**
     * The same for a dependent frame. It can have a map of its channels, otherwise they are the normal ones of its mode.
     *
     * @return 0 if the map is broken.
     */
    private static int getDependentLocations(byte @NotNull [] data, int offset) {
        int locations = getLocations(data, offset);
        if ((offset + CHANNEL_MAP_SIZE) > data.length) return locations;
        // Starts with bsid and dialnorm. The mode TWO_PROGRAMS has dialnorm and compr twice
        long bits = (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, offset + 5) << 5;
        for (int i = (ChannelMode.of((data[offset + 4] >> 1) & 7) == ChannelMode.TWO_PROGRAMS) ? 2 : 1; i > 0; i--) {
            bits <<= 5;
            bits <<= (bits < 0L) ? (1 + 8) : 1;
        }
        // chanmape is the highest bit now, and chanmap comes behind it
        if (bits >= 0L) return locations;
        int map = (int) (bits >>> 47) & 0xFFFF;
        return (ChannelMode.countChannels(map) == ChannelMode.countChannels(locations)) ? map : 0;
    }

    private static boolean hasSyncWord(byte @NotNull [] data, int offset, int size) {
        return (size >= HEADER_SIZE) && ((offset + HEADER_SIZE) <= data.length) && (data[offset] == (byte) (SYNC_WORD >> 8)) && (data[offset + 1] == (byte) SYNC_WORD);
    }

    private static int getVersion(byte @NotNull [] data, int offset) {
        return (data[offset + 5] >> 3) & 0x1F;
    }

    private static boolean isSupported(int version) {
        return (version <= MAX_VERSION) || ((version >= MIN_EXTENDED_VERSION) && (version <= MAX_EXTENDED_VERSION));
    }

}
