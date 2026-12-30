package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.NotNull;

/**
 * Decodes the packets of one audio track to 16-bit samples in pure Java. {@link de.keksuccino.persephone.media.video.AudioDecoders#create} creates the decoder that fits to a track, and the packets
 * come from a {@link de.keksuccino.persephone.media.video.container.Demuxer}. Not thread-safe, and doesn't have to get closed.<br><br>
 *
 * Always use {@link #getChannels()} and {@link #getSampleRate()} to play the samples, and not the values of the {@link de.keksuccino.persephone.media.video.container.AudioTrackInfo}. Those come from
 * the headers of the file and can be different.
 */
public interface AudioDecoder {

    /**
     * 1 for mono or 2 for stereo. Tracks with more channels get mixed to stereo by the decoder. It never changes.
     */
    int getChannels();

    /**
     * Samples per second and channel. It never changes, also not if the track has another rate in the middle.
     */
    int getSampleRate();

    /**
     * The largest number of samples per channel that {@link #decode(byte[], int, int, short[], int)} can write for one packet. So the array for the output needs this number multiplied with
     * {@link #getChannels()}.
     */
    int getMaxSamplesPerPacket();

    /**
     * Decodes one packet. The packets have to come in the order of the track, because they depend on the ones before them.<br><br>
     *
     * The output can have more samples than what should get played. The caller has to throw these away:
     * <ul>
     *     <li>Everything with a negative time, for example what the encoder added at the start of the track. The first sample of a packet has the time
     *     {@link de.keksuccino.persephone.media.video.container.Packet#timestampNanos()}.</li>
     *     <li>The part of a packet that its {@link de.keksuccino.persephone.media.video.container.Packet#discardPaddingNanos()} tells.</li>
     *     <li>Everything before the target of a seek. The first samples after {@link #reset()} don't sound right yet, so decoding has to start a bit earlier.
     *     {@link de.keksuccino.persephone.media.video.container.Demuxer#seek} already returns some earlier audio packets for that reason.</li>
     * </ul>
     *
     * @param packet The array with the data of the packet.
     * @param offset Index of the first byte of the packet.
     * @param size Number of bytes of the packet.
     * @param output Gets the samples, with the channels interleaved. There has to be enough space for {@link #getMaxSamplesPerPacket()} samples per channel after {@code outputOffset}.
     * @param outputOffset Array index of the first value that gets written. To go on behind 100 samples per channel of a stereo track, it's 200.
     * @return The number of samples per channel, so {@link #getChannels()} times as many values got written. It's 0 for packets that can't get decoded, which are ignored. It can also be 0 for the
     *         first packet of a new decoder and after {@link #reset()}.
     */
    int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset);

    /**
     * Forgets all packets so far. Has to be called before decoding continues at a different position, otherwise the sound of both positions gets mixed.
     */
    void reset();

}
