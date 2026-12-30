package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.ac3.Ac3Packets;
import de.keksuccino.persephone.media.video.mp3.Mp3Packets;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a packet of an audio track tells about its sound. MP3 and AC-3 have no setup data at the start of the file, only every single packet has it. The header of the track has the same values, but
 * they are wrong in some files, and with a wrong sample rate the track couldn't get played at all. So the demuxers look at the first packet of such tracks.
 *
 * @param sampleRate Samples per second.
 * @param channels Number of channels, including the one for the subwoofer.
 */
@ApiStatus.Internal
public record AudioFormat(int sampleRate, int channels) {

    /** How many bytes from the start of a packet {@link #read(AudioCodec, byte[], int, int)} needs. */
    public static final int HEADER_SIZE = 8;

    /**
     * If the codec is one of those that only tell their format in the packets.
     */
    public static boolean isInPackets(@Nullable AudioCodec codec) {
        return (codec == AudioCodec.MP3) || (codec == AudioCodec.AC3);
    }

    /**
     * Reads the format of a packet. Only for codecs with {@link #isInPackets(AudioCodec)}.
     *
     * @param size Size of the packet. The array doesn't have to contain more than the first {@link #HEADER_SIZE} bytes of it.
     * @return NULL if the packet is broken.
     */
    @Nullable
    public static AudioFormat read(@NotNull AudioCodec codec, byte @NotNull [] data, int offset, int size) {
        boolean ac3 = codec == AudioCodec.AC3;
        int sampleRate = ac3 ? Ac3Packets.getSampleRate(data, offset, size) : Mp3Packets.getSampleRate(data, offset, size);
        int channels = ac3 ? Ac3Packets.getChannels(data, offset, size) : Mp3Packets.getChannels(data, offset, size);
        return ((sampleRate > 0) && (channels > 0)) ? new AudioFormat(sampleRate, channels) : null;
    }

    /**
     * Some codecs that aren't supported look the same as these ones from the outside, and some files even give them the same name.
     *
     * @param size See {@link #read(AudioCodec, byte[], int, int)}.
     * @return Name of the real codec, or NULL if the packet doesn't have one of those.
     */
    @Nullable
    public static String findOtherCodec(@NotNull AudioCodec codec, byte @NotNull [] data, int offset, int size) {
        if (codec == AudioCodec.AC3) return Ac3Packets.findOtherFormat(data, offset, size);
        return ((codec == AudioCodec.MP3) && Mp3Packets.isOtherLayer(data, offset, size)) ? "MP2" : null;
    }

}
