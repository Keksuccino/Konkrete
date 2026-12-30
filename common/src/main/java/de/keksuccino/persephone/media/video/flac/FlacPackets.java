package de.keksuccino.persephone.media.video.flac;

import org.jetbrains.annotations.NotNull;

/**
 * What containers need to know about FLAC packets without decoding them. A packet is one frame, and all of them can have different lengths.
 */
public final class FlacPackets {

    /** How many bytes from the start of a packet {@link #getSamples(byte[], int, int)} needs. Fewer are fine if the packet is shorter. */
    public static final int HEADER_SIZE = FrameHeader.MAX_SIZE;

    private FlacPackets() {
    }

    /**
     * Returns the number of samples per channel in a packet, or 0 if it doesn't start with an intact frame header.
     *
     * @param size Size of the packet, or how much of it is there.
     */
    public static int getSamples(byte @NotNull [] data, int offset, int size) {
        FrameHeader header = new FrameHeader();
        return header.read(data, offset, size) ? header.blockSize : 0;
    }

    /**
     * Returns the samples per second, or 0 if the headers don't have it.
     *
     * @param codecPrivate The signature "fLaC" and the metadata blocks.
     */
    public static int getSampleRate(byte @NotNull [] codecPrivate) {
        return new FlacHeaders(codecPrivate).sampleRate;
    }

    /**
     * Returns how many samples per channel the longest packet has, as far as the headers tell it. Otherwise it's the largest possible number.
     *
     * @param codecPrivate The signature "fLaC" and the metadata blocks.
     */
    public static int getMaxSamples(byte @NotNull [] codecPrivate) {
        return new FlacHeaders(codecPrivate).maxBlockSize;
    }

    /**
     * Returns the number of channels in the file, or 0 if the headers don't have it. The decoder mixes more than two of them to stereo.
     *
     * @param codecPrivate The signature "fLaC" and the metadata blocks.
     */
    public static int getChannels(byte @NotNull [] codecPrivate) {
        return new FlacHeaders(codecPrivate).channels;
    }

}
