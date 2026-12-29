package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * The size of a frame and how its spectrum is stored. The order of all values in a frame is in table 56 of RFC 6716.<br><br>
 *
 * Most values are only there if the frame has enough space left for them, otherwise they have a default. So very small frames work too, and broken frames can't use more than they have.
 */
final class FrameSettings {

    /** See {@link #spread}. */
    static final int NO_SPREAD = 0;
    static final int AGGRESSIVE_SPREAD = 3;
    private static final int DEFAULT_SPREAD = 2;
    private static final FrequencyTable SPREAD_MODEL = FrequencyTable.of(7, 2, 21, 2);
    /**
     * Tables 60 to 63: the possible values of {@link #tfChanges}, with a row for every size shift. The index in a row is the choice of the band (0 or 1), plus 2 if the flag tf_select is set, plus 4
     * for transient frames.
     */
    private static final byte[][] TF_ADJUSTMENTS = {
            {0, -1, 0, -1, 0, -1, 0, -1},
            {0, -1, 0, -2, 1, 0, 1, -1},
            {0, -2, 0, -3, 2, 0, 1, -1},
            {0, -2, 0, -3, 3, 0, 1, -1},
    };

    /** Channels in the packet. */
    int channels;
    int startBand;
    /** Behind the last coded band. */
    int endBand;
    /** The frame has 120 samples multiplied with 2 to the power of this. */
    int sizeShift;
    /** Transient frames consist of blocks with 120 samples. Their bins are interleaved in the spectrum. */
    boolean isTransient;
    /** How much the pulses get spread, see {@link Spreading}. */
    int spread;
    /** For every band, how much its frequency resolution is higher than normal, as a logarithm to the base of 2. The time resolution is lower by the same factor. */
    final int[] tfChanges = new int[Bands.COUNT];

    void start(int channels, int startBand, int endBand, int samples) {
        this.channels = channels;
        this.startBand = startBand;
        this.endBand = endBand;
        this.sizeShift = Integer.numberOfTrailingZeros(samples / Bands.SHORT_BLOCK);
        this.isTransient = false;
    }

    int getBlocks() {
        return this.isTransient ? (1 << this.sizeShift) : 1;
    }

    /**
     * Reads {@link #isTransient} (section 4.3.1). Has to be called before the energies get read, because the values have a fixed order, and before {@link #readResolutions(RangeDecoder)}, which needs
     * the result.
     */
    void readTransient(@NotNull RangeDecoder range) {
        this.isTransient = (this.sizeShift > 0) && (getFreeBits(range) >= 3) && range.readFlag(3);
    }

    /**
     * Reads {@link #tfChanges} (the time-frequency changes, section 4.3.4.5) and {@link #spread} (section 4.3.4.3).
     */
    void readResolutions(@NotNull RangeDecoder range) {
        int cost = this.isTransient ? 2 : 4;
        int free = getFreeBits(range);
        boolean canSelect = (this.sizeShift > 0) && (free > cost);
        int reserved = canSelect ? 1 : 0;
        int choice = 0;
        int anyChange = 0;
        for (int band = this.startBand; band < this.endBand; band++) {
            if ((free - reserved) >= cost) {
                // The choices are coded as differences to the band before
                if (range.readFlag(cost)) choice ^= 1;
                anyChange |= choice;
                free = getFreeBits(range);
            }
            this.tfChanges[band] = choice;
            cost = this.isTransient ? 4 : 5;
        }
        byte[] adjustments = TF_ADJUSTMENTS[this.sizeShift];
        int table = this.isTransient ? 4 : 0;
        // The flag is only there if it makes a difference
        if (canSelect && (adjustments[table + anyChange] != adjustments[table + 2 + anyChange]) && range.readFlag(1)) table += 2;
        for (int band = this.startBand; band < this.endBand; band++) this.tfChanges[band] = adjustments[table + this.tfChanges[band]];
        this.spread = (getFreeBits(range) >= 4) ? SPREAD_MODEL.read(range) : DEFAULT_SPREAD;
    }

    /**
     * How many bits of the frame aren't used yet. It can be negative in broken frames.
     */
    static int getFreeBits(@NotNull RangeDecoder range) {
        return (range.getSize() << 3) - range.getUsedBits();
    }

}
