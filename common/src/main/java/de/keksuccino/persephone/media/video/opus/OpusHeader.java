package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The identification header "OpusHead" (RFC 7845, section 5.1).<br><br>
 *
 * Every packet can be decoded without it, so missing parts don't matter much: a header that is cut off, that has an impossible number of channels, or that isn't there at all stands for a normal stereo
 * stream. That's also right for mono, it only has the same sound in both channels then.
 */
final class OpusHeader {

    private static final int MAX_CHANNELS = 2;
    private static final byte[] SIGNATURE = { 'O', 'p', 'u', 's', 'H', 'e', 'a', 'd' };
    /** Where the version is in the header, as offset in bytes. Values with more than one byte are little endian. */
    private static final int VERSION = 8;
    /** Offset of the number of channels. */
    private static final int CHANNELS = 9;
    /** Offset of the pre-skip (16 bits), see {@link OpusPackets#getPreSkip(byte[])}. */
    private static final int PRE_SKIP = 10;
    /** Offset of the gain (16 bits, signed). It's in decibels with 8 fractional bits. */
    private static final int OUTPUT_GAIN = 16;
    /** Offset of the mapping family. 0 is normal mono or stereo. */
    private static final int MAPPING_FAMILY = 18;
    /** Offset of the channel mapping, if the family isn't 0: the number of streams, the number of them that are stereo, and the decoded channel for every channel of the output. */
    private static final int CHANNEL_MAPPING = 19;

    final int channels;
    /** Factor for all samples. */
    final float gain;

    OpusHeader(byte @NotNull [] data) throws VideoFormatException {
        boolean valid = hasSignature(data) && (data.length > CHANNELS);
        // Only the upper four bits stand for incompatible changes
        if (valid && ((data[VERSION] & 0xF0) != 0)) throw new VideoFormatException(Problem.BROKEN_DATA, "Opus header has an unknown version");
        int channels = valid ? (data[CHANNELS] & 0xFF) : 0;
        if (channels > MAX_CHANNELS) throw new VideoFormatException(Problem.AUDIO_CHANNELS, channels);
        if (valid && (channels > 0) && (data.length >= (CHANNEL_MAPPING + 2 + channels)) && (data[MAPPING_FAMILY] != 0)) channels = readMapping(data, channels);
        this.channels = (channels > 0) ? channels : MAX_CHANNELS;
        int gain = (valid && (data.length >= (OUTPUT_GAIN + 2))) ? ((data[OUTPUT_GAIN] & 0xFF) | (data[OUTPUT_GAIN + 1] << 8)) : 0;
        this.gain = (float) Math.pow(10.0D, gain / (20.0D * 256.0D));
    }

    private static boolean hasSignature(byte @NotNull [] data) {
        return (data.length >= SIGNATURE.length) && Arrays.equals(data, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length);
    }

    /**
     * See {@link OpusPackets#getPreSkip(byte[])}.
     */
    static int readPreSkip(byte @NotNull [] data) {
        return (hasSignature(data) && (data.length >= (PRE_SKIP + 2))) ? ((data[PRE_SKIP] & 0xFF) | ((data[PRE_SKIP + 1] & 0xFF) << 8)) : 0;
    }

    /**
     * Reads which decoded channel every channel of the output gets (RFC 7845, section 5.1.1). Only normal mono and stereo are supported, and mono for both channels of the output.
     *
     * @return The number of channels to decode. It's 1 if both channels of the output have the sound of the same mono stream.
     * @throws VideoFormatException For everything else, like several streams in every packet, which is how surround sound gets stored.
     */
    private static int readMapping(byte @NotNull [] data, int channels) throws VideoFormatException {
        int streams = data[CHANNEL_MAPPING] & 0xFF;
        int decodedChannels = streams + (data[CHANNEL_MAPPING + 1] & 0xFF);
        int first = data[CHANNEL_MAPPING + 2] & 0xFF;
        int last = data[CHANNEL_MAPPING + 1 + channels] & 0xFF;
        // Several streams in every packet, or channels that are swapped, silent or left out
        if ((streams != 1) || (decodedChannels > channels) || (first != 0) || (last != (decodedChannels - 1))) throw new VideoFormatException(Problem.AUDIO_CODEC, "Multistream Opus");
        return decodedChannels;
    }

}
