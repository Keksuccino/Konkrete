package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * The exponents of a channel, and everything that decides about the precision of its mantissas. The coupling channel has all of that too. A block only sends what changes, everything else stays like
 * in the block before.<br><br>
 *
 * The spectrum of a channel is divided into 256 bins, and the bins that a channel has are the ones from {@link #start} to {@link #end}.
 */
final class CodedChannel {

    static final int MAX_BINS = 256;
    /** The number of bands that the bit allocation divides the bins into. */
    static final int BANDS = 50;
    /** The smallest possible values have this exponent. */
    static final int MAX_EXPONENT = 24;
    /** Strategies for exponents (table 6.4): the ones from the block before, or new ones where every one counts for 1, 2 or 4 bins. */
    static final int REUSE = 0;
    static final int D15 = 1;
    static final int D25 = 2;
    static final int D45 = 3;

    /** How many values a group of three differences can have, with 5 possible values for each of them. */
    private static final int GROUP_VALUES = 5 * 5 * 5;
    /** The three differences of every group, behind each other (section 6.1.3). */
    private static final byte[] DIFFERENCES = new byte[3 * GROUP_VALUES];

    static {
        for (int i = 0; i < GROUP_VALUES; i++) {
            DIFFERENCES[3 * i] = (byte) ((i / 25) - 2);
            DIFFERENCES[(3 * i) + 1] = (byte) (((i / 5) % 5) - 2);
            DIFFERENCES[(3 * i) + 2] = (byte) ((i % 5) - 2);
        }
    }

    /** The first bin, 0 for all channels except for the coupling channel. */
    int start;
    /** The bin behind the last one. */
    int end;
    /** By how many bits every bin is smaller than its mantissa. */
    final byte[] exponents = new byte[MAX_BINS];
    /** The "bit allocation pointers" (bap) of all bins. They tell which quantizer a mantissa has, and so its number of bits, see {@link MantissaReader} and {@link HybridTransform}. */
    final byte[] quantizers = new byte[MAX_BINS];
    /** If something changed that the {@link #quantizers} depend on. */
    boolean quantizersOutdated;

    // Parameters of the bit allocation, see BitAllocation. The names in the comments are the ones of the specification
    /** fsnroffst. */
    int fineSnrOffset;
    /** The index for fgain. */
    int fastGainCode;
    /** Where fastleak and slowleak start. Only for the coupling channel. */
    int fastLeak;
    int slowLeak;
    /** Changes of the masking curve from the delta bit allocation (section 6.2.2.6). The first one belongs to the first band of the channel, also for the coupling channel. */
    final int[] deltas = new int[BANDS];

    /**
     * Forgets everything from earlier blocks. The channel needs new exponents then.
     */
    void reset() {
        this.start = 0;
        this.end = 0;
        this.fineSnrOffset = 0;
        this.fastGainCode = 0;
        this.fastLeak = 0;
        this.slowLeak = 0;
        this.clearDeltas();
    }

    /**
     * Changes which bins the channel has.
     *
     * @param strategy The one for the exponents of the block.
     * @return False if the bins are different from the block before, but the exponents are the same. The first block of a frame has no block before, so it always needs exponents.
     */
    boolean setRange(int start, int end, int strategy) {
        if ((strategy == REUSE) && ((this.start != start) || (this.end != end) || (end == 0))) return false;
        this.start = start;
        this.end = end;
        return true;
    }

    /**
     * Reads new exponents (section 6.1.3). They are stored as differences to the one before, in groups of three.
     *
     * @param strategy 1 to 3.
     * @param exponent The exponent before the first difference.
     * @param position The bin of the first difference.
     * @return False if they are broken.
     */
    boolean readExponents(@NotNull PacketBitReader reader, int strategy, int exponent, int position) {
        byte[] exponents = this.exponents;
        int length = 1 << (strategy - 1);
        // The last group can go over the end by up to 9 bins. The highest possible end is 253, and there it always fits exactly
        while (position < this.end) {
            int group = reader.read(7);
            if (group >= GROUP_VALUES) return false;
            for (int i = 3 * group; i < ((3 * group) + 3); i++) {
                exponent += DIFFERENCES[i];
                if ((exponent < 0) || (exponent > MAX_EXPONENT)) return false;
                for (int last = position + length; position < last; position++) exponents[position] = (byte) exponent;
            }
        }
        this.quantizersOutdated = true;
        return true;
    }

    /**
     * Reads new changes of the masking curve. Every segment has a gap to the one before, a number of bands, and one change for all of them.
     *
     * @param firstBand The first band of the channel.
     * @return False if they are broken.
     */
    boolean readDeltas(@NotNull PacketBitReader reader, int firstBand) {
        this.clearDeltas();
        int band = 0;
        for (int segments = reader.read(3) + 1; segments > 0; segments--) {
            band += reader.read(5);
            int end = band + reader.read(4);
            int code = reader.read(3);
            if ((firstBand + end) > BANDS) return false;
            // See table 4.12: steps of 6 dB, without 0
            int delta = ((code >= 4) ? (code - 3) : (code - 4)) * 128;
            for (; band < end; band++) this.deltas[band] = delta;
        }
        return true;
    }

    void clearDeltas() {
        Arrays.fill(this.deltas, 0);
    }

}
