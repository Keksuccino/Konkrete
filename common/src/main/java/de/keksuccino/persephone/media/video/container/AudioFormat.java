package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.ac3.Ac3Packets;
import de.keksuccino.persephone.media.video.mp3.Mp3Packets;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a packet of an audio track tells about its sound. MP3, AC-3 and E-AC-3 have no setup data at the start of the file, only every single packet has it. The header of the track has the same values,
 * but they are wrong in some files, and with a wrong sample rate the track couldn't get played at all. So the demuxers look at the first packet of such tracks.
 *
 * @param sampleRate Samples per second.
 * @param channels Number of channels, including the one for the subwoofer.
 */
@ApiStatus.Internal
public record AudioFormat(int sampleRate, int channels) {

    /** How many bytes from the start of a packet {@link #read(AudioCodec, byte[], int, int)} always needs. */
    private static final int HEADER_SIZE = 8;
    /** Packets of E-AC-3 with more than 5.1 channels have two or more frames, and every one has up to 4096 bytes. That's enough to see the start of the last one, except for extremely high bitrates. */
    private static final int MAX_EXTENDED_SIZE = 16384;

    /**
     * If the codec is one of those that only tell their format in the packets.
     */
    public static boolean isInPackets(@Nullable AudioCodec codec) {
        return (codec == AudioCodec.MP3) || (codec == AudioCodec.AC3) || (codec == AudioCodec.EAC3);
    }

    /**
     * Tells how many bytes from the start of a packet {@link #read(AudioCodec, byte[], int, int)} needs to find all channels.
     *
     * @param size Size of the packet.
     */
    public static int getNeededSize(@NotNull AudioCodec codec, long size) {
        return (int) Math.min((codec == AudioCodec.EAC3) ? MAX_EXTENDED_SIZE : HEADER_SIZE, size);
    }

    /**
     * Reads the format of a packet. Only for codecs with {@link #isInPackets(AudioCodec)}.
     *
     * @param size Size of the packet. The array doesn't have to contain more of it than {@link #getNeededSize(AudioCodec, long)}.
     * @return NULL if the packet is broken.
     */
    @Nullable
    public static AudioFormat read(@NotNull AudioCodec codec, byte @NotNull [] data, int offset, int size) {
        boolean ac3 = codec != AudioCodec.MP3;
        int sampleRate = ac3 ? Ac3Packets.getSampleRate(data, offset, size) : Mp3Packets.getSampleRate(data, offset, size);
        int channels = ac3 ? Ac3Packets.getChannels(data, offset, size) : Mp3Packets.getChannels(data, offset, size);
        return ((sampleRate > 0) && (channels > 0)) ? new AudioFormat(sampleRate, channels) : null;
    }

    /**
     * Some codecs that aren't supported look the same as these ones from the outside, and some files even give them the same name. Only for codecs with {@link #isInPackets(AudioCodec)}.<br>
     * AC-3 and E-AC-3 don't count as different ones here, because the decoder can play both of them.
     *
     * @param size See {@link #read(AudioCodec, byte[], int, int)}.
     * @return Name of the real codec, or NULL if the packet doesn't have one of those.
     */
    @Nullable
    public static String findOtherCodec(@NotNull AudioCodec codec, byte @NotNull [] data, int offset, int size) {
        if (codec == AudioCodec.MP3) return Mp3Packets.isOtherLayer(data, offset, size) ? "MP2" : null;
        return Ac3Packets.findOtherFormat(data, offset, size);
    }

}
