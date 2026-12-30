package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.nio.charset.StandardCharsets;

/**
 * What the metadata blocks at the start of a track tell about its sound (section 8). Every frame has nearly the same information again, so nothing in here is an error: values that are missing or
 * impossible are 0, and it's up to the decoder if it needs them.
 */
final class FlacHeaders {

    private static final int SIGNATURE = 0x664C6143;
    private static final int BLOCK_HEADER_SIZE = 4;
    private static final int STREAM_INFO = 0;
    private static final int VORBIS_COMMENT = 4;
    /** Not allowed, because the frames start with the same bits. */
    private static final int NO_BLOCK = 127;
    private static final int STREAM_INFO_SIZE = 34;
    private static final int MIN_BITS = 4;
    private static final byte[] CHANNEL_MASK_FIELD = "WAVEFORMATEXTENSIBLE_CHANNEL_MASK=0X".getBytes(StandardCharsets.US_ASCII);

    private final byte[] data;
    /** The largest number of samples per channel in a frame. Files that got joined can have larger ones, because the stream info only belongs to their first part. */
    int maxBlockSize = FrameHeader.MAX_BLOCK_SIZE;
    /** Samples per second, or 0 if it isn't known. */
    int sampleRate;
    /** 1 to 8, or 0 if it isn't known. */
    int channels;
    /** Bits per sample, 4 to 32, or 0 if it isn't known. */
    int bits;
    /** Which speakers the channels are made for, see {@link de.keksuccino.persephone.media.video.audio.Speaker#fromMask}. 0 if the file doesn't tell it, then they have their normal order. */
    int channelMask;

    /**
     * @param codecPrivate The signature "fLaC" and the metadata blocks. The signature can be missing, and there are also files that only have the content of the stream info block. The flag for the last
     *                     block doesn't matter, because some programs set it wrong.
     */
    FlacHeaders(byte @NotNull [] codecPrivate) {
        this.data = codecPrivate;
        int position = ((codecPrivate.length >= 4) && ((int) ByteAccess.BIG_ENDIAN_INTS.get(codecPrivate, 0) == SIGNATURE)) ? 4 : 0;
        if ((codecPrivate.length - position) == STREAM_INFO_SIZE) {
            this.readStreamInfo(position);
            return;
        }
        while ((codecPrivate.length - position) >= BLOCK_HEADER_SIZE) {
            int header = (int) ByteAccess.BIG_ENDIAN_INTS.get(codecPrivate, position);
            position += BLOCK_HEADER_SIZE;
            int type = (header >>> 24) & 0x7F;
            int size = Math.min(header & 0xFFFFFF, codecPrivate.length - position);
            if (type == NO_BLOCK) return;
            if ((type == STREAM_INFO) && (size >= STREAM_INFO_SIZE)) {
                this.readStreamInfo(position);
            } else if (type == VORBIS_COMMENT) {
                this.readComment(position, position + size);
            }
            position += size;
        }
    }

    /**
     * Reads the stream info (section 8.2).
     */
    private void readStreamInfo(int position) {
        // 20 bits for the sample rate, 3 for the channels, 5 for the size of the samples, and the first 4 bits of the number of samples
        int values = (int) ByteAccess.BIG_ENDIAN_INTS.get(this.data, position + 10);
        this.sampleRate = values >>> 12;
        // Programs that didn't know the values yet left everything 0
        if (this.sampleRate == 0) return;
        this.channels = ((values >> 9) & 7) + 1;
        int bits = ((values >> 4) & 31) + 1;
        this.bits = (bits < MIN_BITS) ? 0 : bits;
        int maxBlockSize = (short) ByteAccess.BIG_ENDIAN_SHORTS.get(this.data, position + 2) & 0xFFFF;
        if (maxBlockSize != 0) this.maxBlockSize = maxBlockSize;
    }

    /**
     * Looks for the channel mask in a Vorbis comment (sections 8.6 and 8.6.2): the name of the program, the number of fields and the fields, which are texts like "TITLE=...". Every text has its length in
     * front of it. All numbers in here have their lowest byte first.
     */
    private void readComment(int start, int end) {
        // As long, because the lengths can be anything in broken files
        long position = start + 4L + this.readLength(start, end) + 4L;
        while ((position + 4L) <= end) {
            int field = (int) position + 4;
            long length = this.readLength((int) position, end);
            if ((length > CHANNEL_MASK_FIELD.length) && ((field + length) <= end) && this.isChannelMask(field)) {
                this.readChannelMask(field + CHANNEL_MASK_FIELD.length, (int) (field + length));
                return;
            }
            position = field + length;
        }
    }

    private long readLength(int position, int end) {
        return ((position + 4) <= end) ? ((int) ByteAccess.INTS.get(this.data, position) & 0xFFFFFFFFL) : 0L;
    }

    private boolean isChannelMask(int position) {
        for (int i = 0; i < CHANNEL_MASK_FIELD.length; i++) {
            byte character = this.data[position + i];
            // Capital and small letters are allowed
            if ((((character >= 'a') && (character <= 'z')) ? (character - ('a' - 'A')) : character) != CHANNEL_MASK_FIELD[i]) return false;
        }
        return true;
    }

    private void readChannelMask(int start, int end) {
        int mask = 0;
        for (int i = start; i < end; i++) {
            int digit = Character.digit(this.data[i], 16);
            if (digit < 0) return;
            mask = (mask << 4) | digit;
        }
        this.channelMask = mask;
    }

}
