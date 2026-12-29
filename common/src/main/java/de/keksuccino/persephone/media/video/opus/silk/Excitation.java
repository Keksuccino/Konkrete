package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the excitation of a frame, the signal that goes into the prediction filters (section 4.2.7.8). It's stored in blocks of 16 samples as a small number of pulses.
 */
final class Excitation {

    private static final int BLOCK_LENGTH = 16;
    private static final int MAX_BLOCKS = SilkDecoder.MAX_FRAME_LENGTH / BLOCK_LENGTH;
    /** A pulse count with this value means that every sample of the block has one more low bit. The real count follows. */
    private static final int MORE_LOW_BITS = 17;
    private static final int MAX_LOW_BITS = 10;
    /** The special rate levels after the first and after the last possible {@link #MORE_LOW_BITS}. */
    private static final int LOW_BITS_RATE_LEVEL = 9;
    private static final int LAST_RATE_LEVEL = 10;
    /** From this number of pulses on, the probabilities of the signs stay the same. */
    private static final int MAX_SIGN_PULSES = 6;
    /** Fractional bits of the excitation. */
    private static final int BITS = 14;
    /** The specification has all of these values with 8 fractional bits. Every value that isn't 0 gets pulled towards 0 by the first one. The others are table 53 for every signal type. */
    private static final int MAGNITUDE_REDUCTION = 20 << (BITS - 8);
    private static final int[] LOW_OFFSETS = {25 << (BITS - 8), 25 << (BITS - 8), 8 << (BITS - 8)};
    private static final int[] HIGH_OFFSETS = {60 << (BITS - 8), 60 << (BITS - 8), 25 << (BITS - 8)};

    private final int[] pulseCounts = new int[MAX_BLOCKS];
    private final int[] lowBitCounts = new int[MAX_BLOCKS];
    /** The value of every sample, without the changes of {@link #create}. */
    private final short[] pulses = new short[SilkDecoder.MAX_FRAME_LENGTH];

    /**
     * @param length Samples in the frame. The last block can be longer than that, its other samples are unused.
     */
    void read(@NotNull RangeDecoder range, @NotNull FrameParameters parameters, int length) {
        int blocks = (length + BLOCK_LENGTH - 1) / BLOCK_LENGTH;
        this.readPulseCounts(range, parameters.signalType == FrameParameters.VOICED, blocks);
        Arrays.fill(this.pulses, 0, blocks * BLOCK_LENGTH, (short) 0);
        for (int block = 0; block < blocks; block++) {
            if (this.pulseCounts[block] > 0) this.splitPulses(range, 0, block * BLOCK_LENGTH, this.pulseCounts[block]);
        }
        for (int block = 0; block < blocks; block++) {
            if (this.lowBitCounts[block] > 0) this.readLowBits(range, block * BLOCK_LENGTH, this.lowBitCounts[block]);
        }
        FrequencyTable[] signs = ExcitationTables.SIGN[(2 * parameters.signalType) + (parameters.highOffset ? 1 : 0)];
        for (int block = 0; block < blocks; block++) {
            if ((this.pulseCounts[block] | this.lowBitCounts[block]) != 0) this.readSigns(range, block * BLOCK_LENGTH, signs[Math.min(this.pulseCounts[block], MAX_SIGN_PULSES)]);
        }
    }

    /**
     * Reads how many pulses every block has, and how many low bits its samples have in addition to them (sections 4.2.7.8.1 and 4.2.7.8.2).
     */
    private void readPulseCounts(@NotNull RangeDecoder range, boolean voiced, int blocks) {
        FrequencyTable first = ExcitationTables.PULSE_COUNT[ExcitationTables.RATE_LEVEL[voiced ? 1 : 0].read(range)];
        for (int block = 0; block < blocks; block++) {
            int count = first.read(range);
            int lowBits = 0;
            while (count == MORE_LOW_BITS) {
                lowBits++;
                count = ExcitationTables.PULSE_COUNT[(lowBits == MAX_LOW_BITS) ? LAST_RATE_LEVEL : LOW_BITS_RATE_LEVEL].read(range);
            }
            this.pulseCounts[block] = count;
            this.lowBitCounts[block] = lowBits;
        }
    }

    /**
     * Distributes pulses to the two halves of a part of a block, and goes on with these halves until every sample has its pulses (section 4.2.7.8.3).
     *
     * @param level 0 for a complete block, and one more for every split.
     * @param count At least 1.
     */
    private void splitPulses(@NotNull RangeDecoder range, int level, int position, int count) {
        int left = ExcitationTables.PULSE_SPLIT[level][count - 1].read(range);
        int right = count - left;
        int half = (BLOCK_LENGTH / 2) >> level;
        if (half == 1) {
            this.pulses[position] = (short) left;
            this.pulses[position + 1] = (short) right;
            return;
        }
        if (left > 0) this.splitPulses(range, level + 1, position, left);
        if (right > 0) this.splitPulses(range, level + 1, position + half, right);
    }

    /**
     * Appends more bits to all samples of a block. Loud signals have them, because their values are too large for pulses alone (section 4.2.7.8.4).
     */
    private void readLowBits(@NotNull RangeDecoder range, int position, int count) {
        for (int i = position; i < (position + BLOCK_LENGTH); i++) {
            int magnitude = this.pulses[i];
            for (int bit = 0; bit < count; bit++) magnitude = (magnitude << 1) | ExcitationTables.LOW_BIT.read(range);
            this.pulses[i] = (short) magnitude;
        }
    }

    /**
     * Reads which samples of a block are negative (section 4.2.7.8.5). Samples that are 0 have no sign in the frame.
     */
    private void readSigns(@NotNull RangeDecoder range, int position, @NotNull FrequencyTable table) {
        for (int i = position; i < (position + BLOCK_LENGTH); i++) {
            if ((this.pulses[i] != 0) && (table.read(range) == 0)) this.pulses[i] = (short) -this.pulses[i];
        }
    }

    /**
     * Calculates the final excitation out of the values that {@link #read} got (section 4.2.7.8.6).
     *
     * @param output Gets the excitation (Q14).
     */
    void create(@NotNull FrameParameters parameters, int @NotNull [] output, int length) {
        int offset = (parameters.highOffset ? HIGH_OFFSETS : LOW_OFFSETS)[parameters.signalType];
        int seed = parameters.seed;
        for (int i = 0; i < length; i++) {
            int pulse = this.pulses[i];
            int value = (pulse << BITS) - (Integer.signum(pulse) * MAGNITUDE_REDUCTION) + offset;
            seed = nextRandom(seed);
            output[i] = (seed < 0) ? -value : value;
            seed += pulse;
        }
    }

    /**
     * The linear congruential generator for the noise in the excitation. The highest bits are the most random ones.
     */
    static int nextRandom(int seed) {
        return (seed * 196314165) + 907633515;
    }

}
