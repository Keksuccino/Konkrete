package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;

/**
 * Decodes the packets of one audio track to 16-bit samples in pure Java. Not thread-safe.
 */
public interface AudioDecoder {

    /** Surround sound isn't supported. */
    int MAX_CHANNELS = 2;

    /**
     * 1 to {@link #MAX_CHANNELS}.
     */
    int getChannels();

    /**
     * Samples per second and channel.
     */
    int getSampleRate();

    /**
     * The largest number of samples per channel that {@link #decode(byte[], int, int, short[], int)} can write for one packet.
     */
    int getMaxSamplesPerPacket();

    /**
     * Decodes one packet. The first ones after creating the decoder and after {@link #reset()} can give no samples or ones that don't sound right yet, because packets depend on the ones before them.
     *
     * @param output Gets the samples, with the channels interleaved. There has to be enough space for {@link #getMaxSamplesPerPacket()} samples per channel.
     * @param outputOffset Index in the output array, not multiplied with the number of channels.
     * @return The number of samples per channel. It's 0 for broken packets, which are ignored.
     */
    int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset);

    /**
     * Forgets all packets so far. Has to be called before decoding continues at a different position.
     */
    void reset();

}
