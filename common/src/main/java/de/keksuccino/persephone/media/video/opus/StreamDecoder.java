package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * Decodes one of the streams of a track, which has one or two channels. Mono and stereo tracks have a single one, surround sound has several of them in every packet (see {@link OpusHeader}).<br><br>
 *
 * Reading and decoding are two steps, so all streams of a packet can be checked before one of them gets decoded.
 */
final class StreamDecoder {

    /** The samples of the last packet for every channel, with the range of 16-bit samples. {@link OpusDecoder} creates these arrays, because it knows how long they have to be. */
    final float[][] output;
    private final PacketFrames frames = new PacketFrames();
    private final FrameDecoder frameDecoder;
    private byte[] packet;
    private Configuration configuration;
    /** Channels in the packet, 1 or 2. That can be different from the ones of the output. */
    private int codedChannels;

    StreamDecoder(int channels) {
        this.output = new float[channels][];
        this.frameDecoder = new FrameDecoder(channels);
    }

    void reset() {
        this.frameDecoder.reset();
    }

    /**
     * Finds the frames of the next packet. Doesn't change anything that later packets need.
     *
     * @param offset Where the packet of this stream starts.
     * @param size How many bytes there are. The packets of the streams behind this one can follow in there.
     * @param selfDelimiting If the packet tells where it ends. All streams of a packet except for the last one do that.
     * @return Number of samples per channel, or 0 if the packet is broken.
     */
    int read(byte @NotNull [] data, int offset, int size, boolean selfDelimiting) {
        if (!this.frames.read(data, offset, size, selfDelimiting)) return 0;
        this.packet = data;
        this.configuration = Configuration.of(data[offset]);
        this.codedChannels = ((data[offset] & 4) != 0) ? 2 : 1;
        return this.frames.count * this.configuration.samples();
    }

    /**
     * Where the packet of the next stream starts.
     */
    int getPacketEnd() {
        return this.frames.packetEnd;
    }

    /**
     * Decodes the packet from the last {@link #read} to {@link #output}, which needs enough space for it.
     */
    void decode() {
        PacketFrames frames = this.frames;
        int samples = this.configuration.samples();
        for (int i = 0; i < frames.count; i++) {
            this.frameDecoder.decode(this.packet, frames.offsets[i], frames.sizes[i], this.configuration, this.codedChannels, this.output, i * samples);
        }
    }

    /**
     * See {@link FrameDecoder#getFinalRange()}. It belongs to the last frame of the last packet.
     */
    int getFinalRange() {
        return this.frameDecoder.getFinalRange();
    }

}
