package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The identification header "OpusHead" (RFC 7845, section 5.1).<br><br>
 *
 * Opus itself only knows mono and stereo. Surround sound consists of several of these streams, which are in every packet behind each other: first the ones with two channels, then the ones with a single
 * one. The header tells how many there are, and which channel of the sound gets which decoded channel. That's the channel mapping. Its family decides what the channels stand for:
 * <ul>
 *     <li><b>0:</b> normal mono or stereo with a single stream. The mapping isn't in the header then.</li>
 *     <li><b>1:</b> 1 to 8 channels with the speakers of {@link Speaker#getVorbisDefaults(int)}.</li>
 *     <li><b>255:</b> up to 255 channels without a meaning. In practice, encoders use it for channels that keep the order of other formats, so they get the speakers of
 *     {@link Speaker#getDefaults(int)}.</li>
 *     <li>All others only work with one or two channels. RFC 8486 uses 2 and 3 for ambisonics, whose channels don't belong to speakers.</li>
 * </ul>
 * Every packet of a normal mono or stereo stream can be decoded without the header, so missing parts don't matter much there: a header that is cut off, that has no channels, or that isn't there at all
 * stands for a stereo stream. That's also right for mono, it only has the same sound in both channels then.
 */
final class OpusHeader {

    /** The value of {@link #mapping} for channels that are always silent. */
    static final int SILENT = 255;

    private static final int MAX_STREAM_CHANNELS = 2;
    private static final int MAX_SURROUND_CHANNELS = 8;
    private static final byte[] SIGNATURE = { 'O', 'p', 'u', 's', 'H', 'e', 'a', 'd' };
    /** Where the version is in the header, as offset in bytes. Values with more than one byte are little endian. */
    private static final int VERSION = 8;
    /** Offset of the number of channels. */
    private static final int CHANNELS = 9;
    /** Offset of the pre-skip (16 bits), see {@link OpusPackets#getPreSkip(byte[])}. */
    private static final int PRE_SKIP = 10;
    /** Offset of the gain (16 bits, signed). It's in decibels with 8 fractional bits. */
    private static final int OUTPUT_GAIN = 16;
    private static final int MAPPING_FAMILY = 18;
    /** Offset of the channel mapping, if the family isn't 0: the number of streams, the number of them that are stereo, and the decoded channel for every channel of the sound. */
    private static final int CHANNEL_MAPPING = 19;

    private static final int FAMILY_SINGLE_STREAM = 0;
    private static final int FAMILY_SURROUND = 1;
    private static final int FAMILY_UNKNOWN_SPEAKERS = 255;

    /** What every channel of the sound is made for. */
    final Speaker[] speakers;
    /** The decoded channel for every channel of the sound, or {@link #SILENT}. The streams count one after another, with two channels for the first {@link #stereoStreams} of them. */
    final int[] mapping;
    /** Number of streams in every packet. */
    final int streams;
    final int stereoStreams;
    /** Factor for all samples. */
    final float gain;

    OpusHeader(byte @NotNull [] data) throws VideoFormatException {
        boolean valid = hasSignature(data) && (data.length > CHANNELS);
        // Only the upper four bits stand for incompatible changes
        if (valid && ((data[VERSION] & 0xF0) != 0)) throw new VideoFormatException(Problem.BROKEN_DATA, "Opus header has an unknown version");
        int channels = valid ? (data[CHANNELS] & 0xFF) : 0;
        if (channels == 0) channels = MAX_STREAM_CHANNELS;
        int family = (valid && (data.length > MAPPING_FAMILY)) ? (data[MAPPING_FAMILY] & 0xFF) : FAMILY_SINGLE_STREAM;
        if (channels > getMaxChannels(family)) throw new VideoFormatException(Problem.AUDIO_CHANNELS, channels);
        boolean mapped = (family != FAMILY_SINGLE_STREAM) && (data.length >= (CHANNEL_MAPPING + 2 + channels));
        if (!mapped && (channels > MAX_STREAM_CHANNELS)) throw new VideoFormatException(Problem.BROKEN_DATA, "Opus header is cut off");

        this.speakers = (family == FAMILY_UNKNOWN_SPEAKERS) ? Speaker.getDefaults(channels) : Speaker.getVorbisDefaults(channels);
        this.streams = mapped ? (data[CHANNEL_MAPPING] & 0xFF) : 1;
        this.stereoStreams = mapped ? (data[CHANNEL_MAPPING + 1] & 0xFF) : (channels - 1);
        this.mapping = new int[channels];
        for (int i = 0; i < channels; i++) this.mapping[i] = mapped ? (data[CHANNEL_MAPPING + 2 + i] & 0xFF) : i;
        int decodedChannels = this.streams + this.stereoStreams;
        boolean possible = (this.streams > 0) && (this.stereoStreams <= this.streams) && (decodedChannels <= SILENT);
        for (int channel : this.mapping) possible &= (channel < decodedChannels) || (channel == SILENT);
        if (!possible) throw new VideoFormatException(Problem.BROKEN_DATA, "Opus header has an impossible channel mapping");

        int gain = (valid && (data.length >= (OUTPUT_GAIN + 2))) ? ((data[OUTPUT_GAIN] & 0xFF) | (data[OUTPUT_GAIN + 1] << 8)) : 0;
        this.gain = (float) Math.pow(10.0D, gain / (20.0D * 256.0D));
    }

    private static boolean hasSignature(byte @NotNull [] data) {
        return (data.length >= SIGNATURE.length) && Arrays.equals(data, 0, SIGNATURE.length, SIGNATURE, 0, SIGNATURE.length);
    }

    private static int getMaxChannels(int family) {
        return switch (family) {
            case FAMILY_SURROUND -> MAX_SURROUND_CHANNELS;
            case FAMILY_UNKNOWN_SPEAKERS -> 255;
            default -> MAX_STREAM_CHANNELS;
        };
    }

    /**
     * See {@link OpusPackets#getPreSkip(byte[])}.
     */
    static int readPreSkip(byte @NotNull [] data) {
        return (hasSignature(data) && (data.length >= (PRE_SKIP + 2))) ? ((data[PRE_SKIP] & 0xFF) | ((data[PRE_SKIP + 1] & 0xFF) << 8)) : 0;
    }

}
