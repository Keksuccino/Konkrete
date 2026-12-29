package de.keksuccino.persephone.media.video.vorbis;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * What containers need to know about Vorbis packets without decoding them.<br><br>
 *
 * Every packet is a block of samples that overlaps with the one before. So the length of a packet depends on both of them, see {@link #getSamples(int, int)}.
 */
public final class VorbisPackets {

    private final int sampleRate;
    private final int shortBlockSize;
    private final int longBlockSize;
    private final int modeBits;
    /** For every mode. */
    private final boolean[] longBlocks;

    /**
     * @param codecPrivate The three Vorbis headers with Xiph lacing, see {@link VorbisHeaders}.
     */
    public VorbisPackets(byte @NotNull [] codecPrivate) throws VideoFormatException {
        VorbisHeaders headers = new VorbisHeaders(codecPrivate);
        this.sampleRate = headers.sampleRate;
        this.shortBlockSize = headers.shortBlockSize;
        this.longBlockSize = headers.longBlockSize;
        this.modeBits = headers.modeBits;
        this.longBlocks = new boolean[headers.modes.length];
        for (int i = 0; i < this.longBlocks.length; i++) this.longBlocks[i] = headers.modes[i].longBlock();
    }

    public int getSampleRate() {
        return this.sampleRate;
    }

    /**
     * Returns the block size of a packet, or 0 if the packet is broken. Only needs the first byte (section 4.3.1 of the specification).
     */
    public int getBlockSize(byte @NotNull [] data, int offset, int size) {
        if ((size < 1) || ((data[offset] & 1) != 0)) return 0;
        // There are at most 64 modes, so the number always fits into the first byte
        int mode = (data[offset] >> 1) & ((1 << this.modeBits) - 1);
        if (mode >= this.longBlocks.length) return 0;
        return this.longBlocks[mode] ? this.longBlockSize : this.shortBlockSize;
    }

    /**
     * Returns the block size of the packet before this one, as far as this one tells it. Long blocks have a flag for it, for short ones it's a guess that the one before
     * is short too.
     *
     * @param offset Start of a packet that isn't broken, so {@link #getBlockSize(byte[], int, int)} isn't 0.
     */
    public int getPreviousBlockSize(byte @NotNull [] data, int offset) {
        boolean longBlock = this.getBlockSize(data, offset, 1) == this.longBlockSize;
        // The flag is right behind the mode. Even with 64 modes, it's still in the first byte
        return (longBlock && ((data[offset] >> (1 + this.modeBits)) & 1) != 0) ? this.longBlockSize : this.shortBlockSize;
    }

    /**
     * Returns how many samples per channel a packet has. The first packet after the start and after a seek is an exception: the decoder gives no samples for it. Its
     * length still counts for the times in a file.
     *
     * @param previousBlockSize Block size of the packet before. If that one isn't known, {@link #getPreviousBlockSize(byte[], int)} has the best guess.
     */
    public static int getSamples(int previousBlockSize, int blockSize) {
        return (previousBlockSize + blockSize) / 4;
    }

}
