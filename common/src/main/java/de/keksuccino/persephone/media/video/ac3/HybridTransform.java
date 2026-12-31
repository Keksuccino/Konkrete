package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The adaptive hybrid transform (AHT, section E.2.4 of the specification), which only E-AC-3 has. In steady sound, like a long tone, the 6 blocks of a frame are nearly the same. So the encoder does a
 * second transform over the 6 values that every bin has in these blocks. Most of the sound is in the first result then, and the others need very few bits.<br><br>
 *
 * It gets decided for every channel and frame. The first block of the frame has the mantissas for all blocks, and there are other quantizers (table E.2.2):
 * <ul>
 *     <li>0 has no bits at all.</li>
 *     <li>1 to 7 have a single number for all 6 values of a bin, the one of a vector in the {@link VectorCodebooks}.</li>
 *     <li>8 to 19 have 6 signed numbers with 3 to 16 bits. The ones up to 16 can also have a gain of 2 or 4, which saves 1 or 2 bits for every small value. A larger one gets the lowest possible number
 *     as a sign, and the real value comes behind it as another number.</li>
 * </ul>
 *
 * <b>Undoing the transform is a separate step for legal reasons</b>, see {@link FrameSynthesis}.
 */
final class HybridTransform {

    /**
     * How much louder the noise for bins without a mantissa has to be after the transform. The specification doesn't tell it, but the noise belongs to the values before the transform, like all other
     * mantissas. In real files, these are about as loud as {@link NoiseGenerator}, and every result is the sum of 6 of them.
     */
    static final float NOISE_SCALE = (float) Math.sqrt(FrameReader.MAX_BLOCKS);

    /** The number of bits of every quantizer: of the number of a vector, or of a value without a gain. */
    private static final byte[] BITS = { 0, 2, 3, 4, 5, 7, 8, 9, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 14, 16 };
    /** The first quantizer without vectors. */
    private static final int FIRST_SCALAR = 8;
    /** The distance between two levels of the quantizers from 8 on, for values without a gain. There is an odd number of levels, which divide the range from -1 to 1. */
    private static final float[] STEPS = new float[BITS.length];
    /** With that many bits, all 6 values of a bin fit into a single load, which always has at least 57 bits. */
    private static final int MAX_SHARED_BITS = 9;
    /** The first quantizer that never has a gain, for every mode. The first mode has no gains at all. */
    private static final int[] GAIN_ENDS = { 0, 12, 17, 17 };
    /** The mode where every gain can be 1, 2 or 4, and always three of them are a group. */
    private static final int GROUPED_GAINS = 3;
    /** How many values a group of three gains can have. */
    private static final int GROUP_VALUES = 3 * 3 * 3;
    /** Where the vectors of every quantizer start in the {@link VectorCodebooks}. */
    private static final int[] VECTOR_STARTS = new int[FIRST_SCALAR];

    /** The factors of the transform: the root of 2, multiplied with the cosine of 15, 30, 60 and 75 degrees. The one for 45 degrees is 1. */
    private static final float COS_15 = (float) (Math.sqrt(2.0D) * Math.cos(Math.PI / 12.0D));
    private static final float COS_30 = (float) (Math.sqrt(2.0D) * Math.cos(Math.PI / 6.0D));
    private static final float COS_60 = (float) (Math.sqrt(2.0D) * Math.cos(Math.PI / 3.0D));
    private static final float COS_75 = (float) (Math.sqrt(2.0D) * Math.cos((5.0D * Math.PI) / 12.0D));
    private static final float ROOT_2 = (float) Math.sqrt(2.0D);

    static {
        for (int quantizer = FIRST_SCALAR; quantizer < BITS.length; quantizer++) STEPS[quantizer] = 2.0F / ((1 << BITS[quantizer]) - 1);
        for (int quantizer = 2; quantizer < FIRST_SCALAR; quantizer++) VECTOR_STARTS[quantizer] = VECTOR_STARTS[quantizer - 1] + (FrameReader.MAX_BLOCKS << BITS[quantizer - 1]);
    }

    /** The gains of all bins that have one, as power of 2. The last group of three can go over the end by 2. */
    private final byte[] gains = new byte[CodedChannel.MAX_BINS + 2];

    /**
     * Reads all values of a channel.
     *
     * @param output Gets the values from the start to the end of the channel, for every number of the second transform. {@link #undo} turns them into the spectrums of the blocks.
     * @return False if they are broken.
     */
    boolean read(@NotNull PacketBitReader reader, @NotNull CodedChannel channel, float @NotNull [] @NotNull [] output) {
        int gainEnd = this.readGains(reader, channel);
        if (gainEnd < 0) return false;
        // With the position in a local variable, it's much faster than with the methods of the reader
        int position = reader.getPosition();
        int nextGain = 0;
        for (int bin = channel.start; bin < channel.end; bin++) {
            int quantizer = channel.quantizers[bin];
            int bits = BITS[quantizer];
            float scale = MantissaReader.getScale(channel.exponents[bin]);
            if (quantizer == 0) {
                for (float[] values : output) values[bin] = 0.0F;
            } else if (quantizer < FIRST_SCALAR) {
                int number = (int) (MantissaReader.load(reader.data, reader.size, position) >>> (64 - bits));
                position += bits;
                float[] vectors = VectorCodebooks.getValues();
                int vector = VECTOR_STARTS[quantizer] + (FrameReader.MAX_BLOCKS * number);
                for (int i = 0; i < FrameReader.MAX_BLOCKS; i++) output[i][bin] = vectors[vector + i] * scale;
            } else {
                int gain = (quantizer < gainEnd) ? this.gains[nextGain++] : 0;
                if (gain == 0) {
                    position = readValues(reader, position, bits, STEPS[quantizer] * scale, output, bin);
                } else {
                    position = readValues(reader, position, bits, gain, scale, output, bin);
                }
            }
        }
        reader.setPosition(position);
        return true;
    }

    /**
     * Reads the gains of all bins that have one.
     *
     * @return The first quantizer that has no gain, or -1 if they are broken.
     */
    private int readGains(@NotNull PacketBitReader reader, @NotNull CodedChannel channel) {
        int mode = reader.read(2); // chgaqmod
        int end = GAIN_ENDS[mode];
        if (end == 0) return end;
        int count = 0;
        for (int bin = channel.start; bin < channel.end; bin++) {
            if ((channel.quantizers[bin] >= FIRST_SCALAR) && (channel.quantizers[bin] < end)) count++;
        }
        if (mode == GROUPED_GAINS) {
            for (int i = 0; i < count; i += 3) {
                int group = reader.read(5);
                if (group >= GROUP_VALUES) return -1;
                this.gains[i] = (byte) (group / 9);
                this.gains[i + 1] = (byte) ((group / 3) % 3);
                this.gains[i + 2] = (byte) (group % 3);
            }
        } else {
            // The other two modes have only one possible gain: 2 or 4
            for (int i = 0; i < count; i++) this.gains[i] = (byte) (mode * reader.read(1));
        }
        return end;
    }

    /**
     * Reads the 6 values of a bin without a gain.
     *
     * @param step The distance between two levels.
     * @return The position behind the values.
     */
    private static int readValues(@NotNull PacketBitReader reader, int position, int bits, float step, float @NotNull [] @NotNull [] output, int bin) {
        int shift = 64 - bits;
        if (bits <= MAX_SHARED_BITS) {
            long loaded = MantissaReader.load(reader.data, reader.size, position);
            for (float[] values : output) {
                values[bin] = (int) (loaded >> shift) * step;
                loaded <<= bits;
            }
            return position + (FrameReader.MAX_BLOCKS * bits);
        }
        for (float[] values : output) {
            values[bin] = (int) (MantissaReader.load(reader.data, reader.size, position) >> shift) * step;
            position += bits;
        }
        return position;
    }

    /**
     * Reads the 6 values of a bin with a gain (tables E.2.5 and E.2.6).
     *
     * @param bits The number of bits without a gain.
     * @param gain 1 for a gain of 2, or 2 for a gain of 4.
     * @return The position behind the values.
     */
    private static int readValues(@NotNull PacketBitReader reader, int position, int bits, int gain, float scale, float @NotNull [] @NotNull [] output, int bin) {
        int smallBits = bits - gain;
        int largeSign = -1 << (smallBits - 1);
        float smallStep = scale * MantissaReader.getScale(bits - 1);
        // Large values start where the small ones end, at 1/2 or 1/4, and go up to 1
        int largeBits = (gain == 1) ? (bits - 1) : bits;
        float largeStart = scale * MantissaReader.getScale(gain);
        float largeStep = (scale - largeStart) / ((1 << (largeBits - 1)) - 0.5F);
        for (float[] values : output) {
            // Both numbers together have less bits than what gets loaded
            long loaded = MantissaReader.load(reader.data, reader.size, position);
            int value = (int) (loaded >> (64 - smallBits));
            position += smallBits;
            if (value != largeSign) {
                values[bin] = value * smallStep;
                continue;
            }
            int large = (int) ((loaded << smallBits) >> (64 - largeBits));
            position += largeBits;
            // There is no 0, so -1 is the first negative value
            values[bin] = (large >= 0) ? (largeStart + (large * largeStep)) : (((large + 1) * largeStep) - largeStart);
        }
        return position;
    }

    /**
     * Turns the values from {@link #read} into the spectrums of the 6 blocks (section E.2.4.5). It's an inverse DCT-II with 6 points for every bin.
     *
     * @param values Gets replaced with the spectrums.
     * @param start The first bin.
     * @param end The bin behind the last one.
     */
    static void undo(float @NotNull [] @NotNull [] values, int start, int end) {
        float[] values0 = values[0];
        float[] values1 = values[1];
        float[] values2 = values[2];
        float[] values3 = values[3];
        float[] values4 = values[4];
        float[] values5 = values[5];
        for (int bin = start; bin < end; bin++) {
            // The even numbers are the same in the last three blocks, backwards, and the odd ones are negated there
            float center = values0[bin] + (values4[bin] * COS_60);
            float slope = values2[bin] * COS_30;
            float even0 = center + slope;
            float even1 = values0[bin] - (values4[bin] * ROOT_2);
            float even2 = center - slope;
            float odd0 = (values1[bin] * COS_15) + values3[bin] + (values5[bin] * COS_75);
            float odd1 = values1[bin] - values3[bin] - values5[bin];
            float odd2 = ((values1[bin] * COS_75) - values3[bin]) + (values5[bin] * COS_15);
            values0[bin] = even0 + odd0;
            values1[bin] = even1 + odd1;
            values2[bin] = even2 + odd2;
            values3[bin] = even2 - odd2;
            values4[bin] = even1 - odd1;
            values5[bin] = even0 - odd0;
        }
    }

}
