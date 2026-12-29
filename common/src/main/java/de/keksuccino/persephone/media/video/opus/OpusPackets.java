package de.keksuccino.persephone.media.video.opus;

import org.jetbrains.annotations.NotNull;

/**
 * What containers need to know about Opus without decoding it.
 */
public final class OpusPackets {

    /** All times and sample counts of Opus belong to this rate, no matter what the source of the audio had. */
    public static final int SAMPLE_RATE = 48000;
    /** The longest packets have 120 ms. */
    public static final int MAX_SAMPLES = 5760;

    private OpusPackets() {
    }

    /**
     * Tells how many samples per channel a packet has (RFC 6716, section 3), only with its first two bytes. So the number is also right for packets that are damaged behind them, for which the decoder
     * gives no samples.
     *
     * @param size Size of the packet. It's enough if the first two bytes are there.
     * @return 0 if the packet is broken.
     */
    public static int getSamples(byte @NotNull [] data, int offset, int size) {
        if (size < 1) return 0;
        int frames = switch (data[offset] & 3) {
            case 0 -> 1;
            case 1, 2 -> 2;
            default -> (size > 1) ? (data[offset + 1] & 0x3F) : 0;
        };
        int samples = frames * getFrameSamples(data[offset]);
        return (samples <= MAX_SAMPLES) ? samples : 0;
    }

    /**
     * Tells how many samples per channel at the start of a track don't belong to the sound, because the encoder and the decoder only need them to get started (RFC 7845, section 5.1). The decoder doesn't
     * leave them out, that's the job of whoever knows the times of the packets.
     *
     * @param codecPrivate The identification header "OpusHead".
     * @return 0 if the header is missing or broken.
     */
    public static int getPreSkip(byte @NotNull [] codecPrivate) {
        return OpusHeader.readPreSkip(codecPrivate);
    }

    /**
     * Length of every frame of a packet in samples per channel.
     *
     * @param toc The first byte of the packet (section 3.1).
     */
    static int getFrameSamples(int toc) {
        int size = (toc >> 3) & 3;
        if ((toc & 0x80) != 0) return 120 << size; // CELT: 2.5, 5, 10 and 20 ms
        if ((toc & 0x60) == 0x60) return 480 << (size & 1); // Hybrid: 10 and 20 ms
        return (size == 3) ? 2880 : (480 << size); // SILK: 10, 20, 40 and 60 ms
    }

}
