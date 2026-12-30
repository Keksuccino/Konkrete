package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.video.audio.Crc16;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes frames to exactly the samples that the encoder got (section 9). Not thread-safe.<br><br>
 *
 * Frames don't depend on each other, so there is nothing to forget when decoding continues at another position.
 */
final class FrameDecoder {

    private static final int CHECKSUM_BITS = 16;

    /** The size of the samples for frames that don't tell it, or 0 if it isn't known. */
    private final int defaultBits;
    private final PacketBitReader reader = new PacketBitReader();
    private final SubframeDecoder subframeDecoder = new SubframeDecoder();
    private final Crc16 checksum = new Crc16();
    /** The header of the last frame. */
    final FrameHeader header = new FrameHeader();
    /** The size of the samples of the last frame, 4 to 32. */
    int bits;
    /** The samples of every channel of the last frame, starting with index 0. The arrays can be larger than the frame, and there can be more of them than channels. */
    int[][] samples = new int[0][];
    /** The difference between left and right if it doesn't fit into an int. Empty until a frame needs it. */
    private long[] wideSide = new long[0];

    /**
     * @param defaultBits The size of the samples for frames that don't tell it, 4 to 32. Such frames count as broken if it's 0.
     */
    FrameDecoder(int defaultBits) {
        this.defaultBits = defaultBits;
    }

    /**
     * Goes to the start of a packet. After that, {@link #decodeNext()} decodes its frames.
     */
    void start(byte @NotNull [] packet, int offset, int size) {
        this.reader.start(packet, offset, size);
    }

    /**
     * Decodes the next frame of the packet.
     *
     * @return False if there is none, or if it's broken. No frame behind it can be found then.
     */
    boolean decodeNext() {
        PacketBitReader reader = this.reader;
        FrameHeader header = this.header;
        int start = reader.getPosition() >> 3;
        if (!header.read(reader.data, start, reader.size - start)) return false;
        this.bits = (header.bits != 0) ? header.bits : this.defaultBits;
        if (this.bits == 0) return false;
        this.prepareSamples(header.channels, header.blockSize);
        reader.setPosition((start + header.size) * 8);
        if (!this.readChannels()) return false;
        // Section 9.3
        reader.alignToByte();
        reader.skip(CHECKSUM_BITS);
        return !reader.isExhausted() && (this.checksum.calculate(reader.data, start, reader.getPosition() >> 3) == 0);
    }

    private void prepareSamples(int channels, int blockSize) {
        if (this.samples.length < channels) this.samples = Arrays.copyOf(this.samples, channels);
        for (int channel = 0; channel < channels; channel++) {
            if ((this.samples[channel] == null) || (this.samples[channel].length < blockSize)) this.samples[channel] = new int[blockSize];
        }
    }

    /**
     * Reads the subframes of all channels, and calculates left and right if the frame has the difference between them instead (section 4.2).
     */
    private boolean readChannels() {
        int blockSize = this.header.blockSize;
        int mode = this.header.channelMode;
        int sideChannel = (mode < FrameHeader.LEFT_SIDE) ? -1 : ((mode == FrameHeader.SIDE_RIGHT) ? 0 : 1);
        // The difference of two numbers needs one bit more
        boolean wide = (sideChannel >= 0) && (this.bits == 32);
        if (wide && (this.wideSide.length < blockSize)) this.wideSide = new long[blockSize];
        for (int channel = 0; channel < this.header.channels; channel++) {
            boolean side = channel == sideChannel;
            boolean valid = (side && wide) ? this.subframeDecoder.decodeWide(this.reader, this.samples[channel], this.wideSide, blockSize) : this.subframeDecoder.decode(this.reader, side ? (this.bits + 1) : this.bits, this.samples[channel], blockSize);
            if (!valid) return false;
        }
        if (wide) {
            StereoRestorer.restoreWide(mode, this.samples, sideChannel ^ 1, this.wideSide, blockSize);
        } else if (sideChannel >= 0) {
            StereoRestorer.restore(mode, this.samples[0], this.samples[1], blockSize);
        }
        return true;
    }

}
