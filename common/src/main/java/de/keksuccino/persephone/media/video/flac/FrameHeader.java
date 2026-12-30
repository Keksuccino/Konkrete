package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;

/**
 * The header at the start of every frame (section 9.1). It has everything that is needed to decode the frame, so frames don't depend on each other. Only a few unusual sample rates and sample sizes
 * are missing in it, those are in the stream info of the track ({@link FlacHeaders}).<br><br>
 *
 * All of it is whole bytes: the sync code, codes for the properties, the number of the frame, the values that don't have a code, and a checksum.
 */
final class FrameHeader {

    /** No header is longer: 4 bytes, up to 7 for the number, up to 2 for each of the block size and the sample rate, and the checksum. */
    static final int MAX_SIZE = 16;
    static final int MAX_BLOCK_SIZE = 65535;
    static final int MAX_CHANNELS = 8;

    // The values of the channels bits for stereo sound where one channel is replaced by the difference of both (section 9.1.3)
    static final int LEFT_SIDE = 8;
    static final int SIDE_RIGHT = 9;
    static final int MID_SIDE = 10;

    private static final int SYNC_CODE = 0b111111111111100;
    private static final int BLOCK_SIZE_IN_8_BITS = 6;
    private static final int BLOCK_SIZE_IN_16_BITS = 7;
    private static final int KILOHERTZ_IN_8_BITS = 12;
    private static final int HERTZ_IN_16_BITS = 13;
    private static final int TEN_HERTZ_IN_16_BITS = 14;
    /** Section 9.1.2. */
    private static final int[] SAMPLE_RATES = { 0, 88200, 176400, 192000, 8000, 16000, 22050, 24000, 32000, 44100, 48000, 96000 };
    /** Section 9.1.4. Code 3 is reserved. */
    private static final int[] SAMPLE_BITS = { 0, 8, 12, -1, 16, 20, 24, 32 };
    private static final int CHECKSUM_POLYNOMIAL = 0x107;

    /** Samples per channel, 1 to {@link #MAX_BLOCK_SIZE}. */
    int blockSize;
    /** 0 if it's only in the stream info. */
    int sampleRate;
    /** 1 to 8. */
    int channels;
    /** How the channels are stored: {@link #LEFT_SIDE}, {@link #SIDE_RIGHT}, {@link #MID_SIDE}, or something else if every channel is stored on its own. */
    int channelMode;
    /** Bits per sample, or 0 if that's only in the stream info. */
    int bits;
    /** Number of bytes. */
    int size;

    /**
     * Reads a header.
     *
     * @param offset Index of the first byte of the frame.
     * @param size How many bytes may get read from there on. {@link #MAX_SIZE} are always enough.
     * @return False if there is no intact header at this position. The fields are useless then.
     */
    boolean read(byte @NotNull [] data, int offset, int size) {
        if (size < 6) return false;
        // The lowest bit is the blocking strategy. It only tells what the number of the frame counts
        int start = (short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, offset) & 0xFFFF;
        int blockSizeCode = (data[offset + 2] >> 4) & 0xF;
        int sampleRateCode = data[offset + 2] & 0xF;
        this.channelMode = (data[offset + 3] >> 4) & 0xF;
        this.bits = SAMPLE_BITS[(data[offset + 3] >> 1) & 7];
        boolean reserved = (blockSizeCode == 0) || (sampleRateCode == 15) || (this.channelMode > MID_SIDE) || (this.bits < 0) || ((data[offset + 3] & 1) != 0);
        if (((start >> 1) != SYNC_CODE) || reserved) return false;
        this.channels = (this.channelMode < LEFT_SIDE) ? (this.channelMode + 1) : 2;

        int numberSize = getNumberSize(data[offset + 4]);
        int position = offset + 4 + numberSize;
        int blockSizeBytes = (blockSizeCode == BLOCK_SIZE_IN_8_BITS) ? 1 : ((blockSizeCode == BLOCK_SIZE_IN_16_BITS) ? 2 : 0);
        int sampleRateBytes = (sampleRateCode == KILOHERTZ_IN_8_BITS) ? 1 : ((sampleRateCode >= HERTZ_IN_16_BITS) ? 2 : 0);
        this.size = 4 + numberSize + blockSizeBytes + sampleRateBytes + 1;
        if ((numberSize == 0) || (this.size > size) || (calculateChecksum(data, offset, this.size) != 0)) return false;
        this.blockSize = switch (blockSizeCode) {
            case 1 -> 192;
            case 2, 3, 4, 5 -> 144 << blockSizeCode;
            case BLOCK_SIZE_IN_8_BITS -> (data[position] & 0xFF) + 1;
            case BLOCK_SIZE_IN_16_BITS -> ((short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, position) & 0xFFFF) + 1;
            default -> 1 << blockSizeCode;
        };
        position += blockSizeBytes;
        this.sampleRate = switch (sampleRateCode) {
            case KILOHERTZ_IN_8_BITS -> (data[position] & 0xFF) * 1000;
            case HERTZ_IN_16_BITS -> (short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, position) & 0xFFFF;
            case TEN_HERTZ_IN_16_BITS -> ((short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, position) & 0xFFFF) * 10;
            default -> SAMPLE_RATES[sampleRateCode];
        };
        return this.blockSize <= MAX_BLOCK_SIZE;
    }

    /**
     * Returns the number of bytes of the frame number or sample number, which is stored like a character in UTF-8 (section 9.1.5): the ones at the start of the first byte tell the number of bytes if
     * there are several. The number itself isn't needed, because the times of the packets are in the video file.
     *
     * @return 1 to 7, or 0 if it's no valid first byte.
     */
    private static int getNumberSize(byte first) {
        int ones = Integer.numberOfLeadingZeros(~(first << 24));
        if (ones == 0) return 1;
        return ((ones == 1) || (ones == 8)) ? 0 : ones;
    }

    /**
     * Section 9.1.8. It's 0 if the last one of the bytes is the correct checksum of the others.
     */
    private static int calculateChecksum(byte @NotNull [] data, int offset, int size) {
        int checksum = 0;
        for (int i = offset; i < (offset + size); i++) {
            checksum ^= data[i] & 0xFF;
            for (int bit = 0; bit < 8; bit++) checksum = (checksum << 1) ^ ((checksum >> 7) * CHECKSUM_POLYNOMIAL);
        }
        return checksum;
    }

}
